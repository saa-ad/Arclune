package com.arclune.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.theme.ArcluneTheme

/**
 * Discreet Sources, Providers & Troubleshooting destination reachable from Settings.
 * Provider brand names stay centralized here and in About — never cluttering normal playback UI.
 */
@Composable
fun SourcesAndDiagnosticsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState = viewModel.uiState.collectAsStateWithLifecycle().value

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            ArcluneTheme.colors.deep.copy(alpha = 0.34f),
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
                        text = "SOURCES & DIAGNOSTICS",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.sp,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ArcluneTheme.colors.textPrimary
                    )
                }
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "diag_card") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.85f),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            ArcluneTheme.colors.border.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.Info, contentDescription = null, tint = ArcluneTheme.colors.accent, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Build & Library Diagnostics",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = ArcluneTheme.colors.textPrimary
                                )
                            }
                            DiagMetricRow("Application ID", uiState.applicationId)
                            DiagMetricRow("Version", "${uiState.appVersion} (Build ${uiState.buildNumber})")
                            DiagMetricRow("Database schema", "Room v${uiState.databaseSchemaVersion}")
                            DiagMetricRow("Library tracks", "${uiState.libraryTrackCount}")
                            DiagMetricRow("Playlists", "${uiState.playlistCount}")
                            DiagMetricRow("Bookmarks", "${uiState.bookmarkCount}")
                            DiagMetricRow("Download records", "${uiState.downloadCount}")
                            DiagMetricRow("Downloaded storage", SettingsViewModel.formatStorageBytes(uiState.downloadedBytes))
                            DiagMetricRow("Stream cache", SettingsViewModel.formatStorageBytes(uiState.streamCacheBytes))
                        }
                    }
                }

                item(key = "providers_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Icon(Icons.Outlined.Hub, contentDescription = null, tint = ArcluneTheme.colors.accent, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Integrated Sources & Services",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = ArcluneTheme.colors.textPrimary
                        )
                    }
                    Text(
                        text = "Normal browsing stays clean and source-neutral. Full catalog, lyrics, and troubleshooting details are kept here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ArcluneTheme.colors.textSecondary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                items(items = ProviderTransparency.services, key = { it.id }) { service ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.65f),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            ArcluneTheme.colors.border.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = service.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = ArcluneTheme.colors.textPrimary
                            )
                            Text(
                                text = service.capabilities,
                                style = MaterialTheme.typography.bodySmall,
                                color = ArcluneTheme.colors.textSecondary
                            )
                        }
                    }
                }

                item(key = "troubleshoot_note") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.55f),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            ArcluneTheme.colors.border.copy(alpha = 0.32f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Troubleshooting",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = ArcluneTheme.colors.textPrimary
                            )
                            Text(
                                text = "• Stream links expire occasionally — tap Retry or replay the song to refresh it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ArcluneTheme.colors.textSecondary
                            )
                            Text(
                                text = "• If a preview track has no full version available, it stays playable as a 30-second clip without downloading.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ArcluneTheme.colors.textSecondary
                            )
                            Text(
                                text = "• Clearing the playback cache removes temporary buffered audio only — your downloads and playlists stay untouched.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ArcluneTheme.colors.textSecondary
                            )
                        }
                    }
                }

                item(key = "sources_spacer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun DiagMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = ArcluneTheme.colors.textMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = ArcluneTheme.colors.textPrimary
        )
    }
}

package com.arclune.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.ui.branding.ArcluneBrandVariant
import com.arclune.ui.branding.ArcluneSymbol
import com.arclune.ui.branding.ArcluneTagline
import com.arclune.ui.branding.ArcluneWordmark
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.components.CrimsonHairline
import com.arclune.ui.components.TopEdgeFadeScrim
import com.arclune.ui.theme.ArcluneTheme

@Composable
fun AboutScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState = viewModel.uiState.collectAsStateWithLifecycle().value
    val listState = rememberLazyListState()
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val isScrolled by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 20
        }
    }
    val topBarScrimAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 0.92f else 0f,
        animationSpec = if (isReducedMotion) tween(0) else tween(160),
        label = "aboutTopBarScrim"
    )
    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val maxWidthModifier = if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) {
        Modifier.widthIn(max = adaptiveLayout.contentMaxWidth)
    } else {
        Modifier
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            ArcluneTheme.colors.deep.copy(alpha = 0.42f),
                            ArcluneTheme.colors.atmosphere.copy(alpha = 0.16f),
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
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ArcluneTheme.colors.secondaryBg.copy(alpha = topBarScrimAlpha))
                ) {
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
                            text = "ABOUT ARCLUNE",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 15.sp,
                                letterSpacing = 1.6.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = ArcluneTheme.colors.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(maxWidthModifier)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 10.dp,
                        bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item(key = "about_hero") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    ArcluneSymbol(
                                        size = 48.dp,
                                        variant = ArcluneBrandVariant.CRIMSON
                                    )
                                    Column {
                                        ArcluneWordmark(
                                            fontSize = 22.sp,
                                            letterSpacing = 5.sp,
                                            color = ArcluneTheme.colors.textPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        ArcluneTagline(
                                            fontSize = 9.5.sp,
                                            letterSpacing = 2.6.sp,
                                            color = ArcluneTheme.colors.accent
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "ARCLUNE is an offline-first music player crafted for focused listening — combining your local library, trustworthy offline downloads, synchronized lyrics, and real-time audio visualization in one calm, cohesive interface.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ArcluneTheme.colors.textSecondary
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.75f),
                                    border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = "Version ${uiState.appVersion}  ·  Build ${uiState.buildNumber}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = ArcluneTheme.colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    item(key = "about_highlights") {
                        AboutSectionCard(title = "CORE CAPABILITIES") {
                            FeatureHighlightRow(
                                icon = Icons.Outlined.LibraryMusic,
                                title = "Unified Library & Playlists",
                                description = "Device files, offline downloads, bookmarks, drag-reorder playlists, and playlist import live side by side."
                            )
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.3f))
                            FeatureHighlightRow(
                                icon = Icons.Outlined.CloudDownload,
                                title = "Offline Downloads & Separate Cache",
                                description = "Downloaded tracks remain stored persistently offline, completely isolated from the temporary streaming cache."
                            )
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.3f))
                            FeatureHighlightRow(
                                icon = Icons.Outlined.Lyrics,
                                title = "Synchronized Lyrics",
                                description = "Line- and word-synced lyrics with manual calibration offset and multi-source fallback when available."
                            )
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.3f))
                            FeatureHighlightRow(
                                icon = Icons.Outlined.GraphicEq,
                                title = "Real-Time Visualizer",
                                description = "Five distinct PCM/FFT visualizers — Spectrum Bars, Waveform, Spectrogram, Frequency Landscape, and Audio Halo."
                            )
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.3f))
                            FeatureHighlightRow(
                                icon = Icons.Outlined.VerifiedUser,
                                title = "Privacy-First Local State",
                                description = "Your playlists, listening history, bookmarks, and settings are stored locally on your device."
                            )
                        }
                    }

                    item(key = "about_credits") {
                        AboutSectionCard(title = "CREATORS & DESIGN") {
                            AboutKeyValueRow(label = "Development", value = uiState.developer)
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.3f))
                            AboutKeyValueRow(label = "Design System", value = uiState.designer)
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.3f))
                            AboutKeyValueRow(label = "Architecture", value = "Android · Kotlin · Compose · Media3")
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.3f))
                            AboutKeyValueRow(label = "Package", value = uiState.applicationId)
                        }
                    }

                    item(key = "about_stack") {
                        AboutSectionCard(title = "TECHNOLOGY STACK") {
                            CreditRow(name = "Jetpack Compose & Material 3", role = "Declarative reactive UI & adaptive layouts")
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.25f))
                            CreditRow(name = "AndroidX Media3 & ExoPlayer", role = "Playback engine, gapless buffering, and MediaSession")
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.25f))
                            CreditRow(name = "Room SQLite Database", role = "Persistent library metadata, playlists, and bookmarks")
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.25f))
                            CreditRow(name = "Kotlin Coroutines & Flow", role = "Structured concurrency and reactive state pipelines")
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.25f))
                            CreditRow(name = "Coil", role = "Asynchronous artwork decoding and memory caching")
                            CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.25f))
                            CreditRow(name = "OkHttp, Retrofit & Jsoup", role = "Network transport, catalog APIs, and playlist parsing")
                        }
                    }

                    item(key = "about_sources") {
                        AboutSectionCard(title = "INTEGRATED SOURCES") {
                            ProviderTransparency.services.forEachIndexed { idx, service ->
                                if (idx > 0) {
                                    CrimsonHairline(color = ArcluneTheme.colors.border.copy(alpha = 0.25f))
                                }
                                CreditRow(
                                    name = service.name,
                                    role = service.capabilities
                                )
                            }
                        }
                    }

                    item(key = "about_licensing") {
                        AboutSectionCard(title = ProviderTransparency.LEGAL_TITLE.uppercase()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ProviderTransparency.legalParagraphs.forEach { paragraph ->
                                    Text(
                                        text = paragraph,
                                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                        color = ArcluneTheme.colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                if (isScrolled) {
                    TopEdgeFadeScrim(
                        modifier = Modifier.align(Alignment.TopCenter),
                        height = 16.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.42f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = ArcluneTheme.colors.accent
            )
            Spacer(modifier = Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
private fun FeatureHighlightRow(
    icon: ImageVector,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ArcluneTheme.colors.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = ArcluneTheme.colors.textSecondary
            )
        }
    }
}

@Composable
private fun AboutKeyValueRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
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

@Composable
private fun CreditRow(
    name: String,
    role: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = ArcluneTheme.colors.textPrimary
        )
        Text(
            text = role,
            style = MaterialTheme.typography.bodySmall,
            color = ArcluneTheme.colors.textMuted
        )
    }
}

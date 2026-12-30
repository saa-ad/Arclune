package com.arclune.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.ui.components.ArcluneChip
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.theme.ArcluneTheme

@Immutable
internal data class HelpTopic(
    val id: String,
    val category: String,
    val title: String,
    val summary: String,
    val steps: List<String>,
    val icon: ImageVector
)

internal object ArcluneHelpCatalog {
    val topics: List<HelpTopic> = listOf(
        HelpTopic(
            id = "home",
            category = "Discovery",
            title = "Home & Personalized Discovery",
            summary = "Jump right back into recent tracks, featured collections, and smart suggestions from your library and online catalog.",
            steps = listOf(
                "Tap any song card to play immediately; pull down to refresh recommendations.",
                "Use the top Settings icon anytime to customize playback, visualizer, motion, or storage."
            ),
            icon = Icons.Outlined.Home
        ),
        HelpTopic(
            id = "search",
            category = "Discovery",
            title = "Search, Recent Searches & Suggestions",
            summary = "Find local device tracks, downloaded songs, albums, artists, playlists, and online catalog entries from one unified bar.",
            steps = listOf(
                "Type a query and tap Search on the keyboard or the submit button (typing avoids unnecessary requests).",
                "Filter submitted results cleanly across All, Songs, Albums, Artists, and Playlists.",
                "Recent Searches save automatically in your local database and can be removed individually or cleared in Settings."
            ),
            icon = Icons.Outlined.Search
        ),
        HelpTopic(
            id = "collections",
            category = "Library",
            title = "Artists & Albums",
            summary = "Open rich Artist and Album pages with atmospheric artwork headers, discography shelves, and complete tracklists.",
            steps = listOf(
                "Tap any track to start playing from that exact position with album or artist queue context preserved.",
                "Use Play or Shuffle in the hero bar to control playback order atomically.",
                "Bookmark albums or follow artists to save them into your unified Bookmarks library."
            ),
            icon = Icons.Outlined.Album
        ),
        HelpTopic(
            id = "playlists",
            category = "Library",
            title = "Playlists & Hold-to-Drag Reordering",
            summary = "Create, rename, set custom covers, bookmark, add songs, and reorder tracks cleanly.",
            steps = listOf(
                "Hold the small drag handle on the right side of any song row and drag up or down to move it.",
                "Drag near the top or bottom edge of the screen to auto-scroll through long playlists.",
                "Normal tapping continues to play that song without conflicting with dragging.",
                "Changes save automatically and stay synced even if you close and reopen the playlist."
            ),
            icon = Icons.Outlined.DragHandle
        ),
        HelpTopic(
            id = "import",
            category = "Library",
            title = "Importing Playlists",
            summary = "Bring playlists from public Spotify links, public Apple Music links, or pasted tracklists/M3U files.",
            steps = listOf(
                "Open Settings → Import Playlist.",
                "Paste a public Spotify or Apple Music playlist URL, or switch to Paste Tracklist (one 'Artist - Title' per line).",
                "Review every matched song before importing: Local, Full Track, 30s Preview, Ambiguous, Duplicate, and Not Found are clearly separated.",
                "Private or restricted playlists cannot be accessed directly — paste the tracklist instead."
            ),
            icon = Icons.Outlined.LibraryMusic
        ),
        HelpTopic(
            id = "bookmarks",
            category = "Library",
            title = "Unified Bookmarks",
            summary = "Save songs, albums, artists, and playlists in one canonical library backed by Room.",
            steps = listOf(
                "Tap the Bookmark icon on any song, album, playlist, or artist screen.",
                "Open Library → Bookmarks to filter by All, Songs, Albums, Artists, or Playlists.",
                "Counts always stay deduplicated and synchronized across the whole app."
            ),
            icon = Icons.Outlined.Bookmark
        ),
        HelpTopic(
            id = "player_queue",
            category = "Playback",
            title = "Full Player, Queue & Smart Auto-Queue",
            summary = "Expand the mini-player for artwork roulette, synced lyrics, track details, and queue management.",
            steps = listOf(
                "Playing from a Playlist, Album, or Artist keeps that exact sequence and provenance.",
                "Playing a single song by itself automatically adds genuinely similar tracks after it (toggleable in Settings → Playback & Queue).",
                "Manually editing or reordering your queue always takes priority over auto-recommendations."
            ),
            icon = Icons.Outlined.PlayCircleOutline
        ),
        HelpTopic(
            id = "full_version",
            category = "Playback",
            title = "Full-Version Search for Previews",
            summary = "When a 30-second preview is playing, ARCLUNE automatically searches for a matching full-length recording.",
            steps = listOf(
                "Look for the compact status banner inside Search, Album, Artist, or the Full Player.",
                "When a match is ready, tap Play full song — playback switches cleanly while keeping your position.",
                "You can also open the Full Player overflow menu and tap Find full version anytime."
            ),
            icon = Icons.Outlined.Tune
        ),
        HelpTopic(
            id = "lyrics_visualizer",
            category = "Playback",
            title = "Synced Lyrics & Audio Visualizer",
            summary = "Switch between Main and Lyrics tabs in the Full Player for word/line-synced lyrics and real-time FFT visualization.",
            steps = listOf(
                "Use the player overflow menu to reload lyrics, pick another lyric source, or adjust sync offset (-5s to +5s).",
                "Configure visualizer style (Spectrum, Waveform, Spectrogram, Landscape, Halo) and sensitivity in Settings → Playback & Queue."
            ),
            icon = Icons.Outlined.GraphicEq
        ),
        HelpTopic(
            id = "downloads",
            category = "Offline",
            title = "Downloads & Offline Storage",
            summary = "Download supported tracks for reliable offline playback with file integrity checks.",
            steps = listOf(
                "Tap the download icon in Search results or the song menu to queue an offline download.",
                "Manage active, paused, failed, or completed downloads in Library → Downloads or Settings → Downloads & Storage."
            ),
            icon = Icons.Outlined.CloudDownload
        ),
        HelpTopic(
            id = "activity",
            category = "Insights",
            title = "Activity & Listening Statistics",
            summary = "See real listening totals, foreground app usage, Listening Rhythm bars, Top Songs, Favorite Artists, and Most Played Playlist.",
            steps = listOf(
                "Switch between Today, This week, This month, This year, and All time.",
                "Plays count toward statistics once listened for 30 seconds (or 80% for short tracks)."
            ),
            icon = Icons.Outlined.BarChart
        ),
        HelpTopic(
            id = "settings_sources",
            category = "System",
            title = "Reduced Motion, Cache & Source Troubleshooting",
            summary = "Tune performance for any device, manage local caches, and view integrated music sources discreetly.",
            steps = listOf(
                "Enable Reduced Motion in Settings → Appearance & Motion for instant transitions on older hardware or sensitivity preferences.",
                "Clear the temporary playback stream cache or local search/listening history in Settings → Downloads & Storage or Privacy & Data.",
                "Visit Settings → Sources & Providers for transparency details and troubleshooting when an online track fails to load."
            ),
            icon = Icons.Outlined.Settings
        )
    )
}

@Composable
fun HelpCenterScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var expandedId by remember { mutableStateOf<String?>("playlists") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val isScrolled by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 20
        }
    }
    val topBarScrimAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isScrolled) 0.92f else 0f,
        animationSpec = if (isReducedMotion) androidx.compose.animation.core.tween(0) else androidx.compose.animation.core.tween(160),
        label = "helpTopBarScrim"
    )

    val categories = remember {
        listOf("All") + ArcluneHelpCatalog.topics.map { it.category }.distinct()
    }
    val filteredTopics = remember(searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        ArcluneHelpCatalog.topics.filter { topic ->
            val catOk = selectedCategory == "All" || topic.category == selectedCategory
            val queryOk = q.isBlank() ||
                topic.title.lowercase().contains(q) ||
                topic.summary.lowercase().contains(q) ||
                topic.steps.any { it.lowercase().contains(q) } ||
                topic.category.lowercase().contains(q)
            catOk && queryOk
        }
    }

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
                            text = "LEARN ARCLUNE",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 15.sp,
                                letterSpacing = 1.4.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = ArcluneTheme.colors.textPrimary
                        )
                    }
                }
            }
        ) { innerPadding ->
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "help_intro") {
                    Text(
                        text = "Explore how every feature in ARCLUNE works — always here whenever you need a quick refresher.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textSecondary
                    )
                }

                item(key = "help_search") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        shape = RoundedCornerShape(14.dp),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        placeholder = {
                            Text(
                                "Search guides (reorder, import, queue…)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ArcluneTheme.colors.textMuted,
                                maxLines = 1
                            )
                        },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = null,
                                tint = ArcluneTheme.colors.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotBlank()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = "Clear guide search",
                                        tint = ArcluneTheme.colors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ArcluneTheme.colors.accent,
                            unfocusedBorderColor = ArcluneTheme.colors.border.copy(alpha = 0.65f),
                            focusedContainerColor = ArcluneTheme.colors.cardSurface.copy(alpha = 0.92f),
                            unfocusedContainerColor = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.72f),
                            cursorColor = ArcluneTheme.colors.accent,
                            focusedTextColor = ArcluneTheme.colors.textPrimary,
                            unfocusedTextColor = ArcluneTheme.colors.textPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item(key = "help_categories") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        categories.forEach { cat ->
                            ArcluneChip(
                                text = cat,
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat }
                            )
                        }
                    }
                }

                items(items = filteredTopics, key = { it.id }) { topic ->
                    val isExpanded = expandedId == topic.id
                    HelpTopicCard(
                        topic = topic,
                        isExpanded = isExpanded,
                        onToggle = {
                            expandedId = if (isExpanded) null else topic.id
                        }
                    )
                }

                if (filteredTopics.isEmpty()) {
                    item(key = "help_empty") {
                        Text(
                            text = "No guide topics match \"$searchQuery\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    }
                }

                item(key = "help_bottom_spacer") {
                    Spacer(modifier = Modifier.height(28.dp))
                }
            }
        }
    }
}

@Composable
private fun HelpTopicCard(
    topic: HelpTopic,
    isExpanded: Boolean,
    onToggle: () -> Unit
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val borderColor = if (isExpanded) {
        ArcluneTheme.colors.accent.copy(alpha = 0.48f)
    } else {
        ArcluneTheme.colors.border.copy(alpha = 0.4f)
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ArcluneTheme.colors.cardSurface.copy(alpha = 0.85f),
        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onToggle)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ArcluneTheme.colors.accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = topic.icon,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = topic.category.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ArcluneTheme.colors.accent
                    )
                    Text(
                        text = topic.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = ArcluneTheme.colors.textPrimary
                    )
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = ArcluneTheme.colors.textMuted
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = if (isReducedMotion) fadeIn(tween(0)) else fadeIn(tween(150)) + expandVertically(tween(180)),
                exit = if (isReducedMotion) fadeOut(tween(0)) else fadeOut(tween(120)) + shrinkVertically(tween(160))
            ) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = topic.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    topic.steps.forEachIndexed { idx, step ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "${idx + 1}.",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = ArcluneTheme.colors.accent
                            )
                            Text(
                                text = step,
                                style = MaterialTheme.typography.bodySmall,
                                color = ArcluneTheme.colors.textPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

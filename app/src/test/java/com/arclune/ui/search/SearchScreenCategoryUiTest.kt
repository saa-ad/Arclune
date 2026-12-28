package com.arclune.ui.search

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import com.arclune.core.model.MediaId
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.library.CatalogCollectionRoute
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchScreenCategoryUiTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun searchResultsPane_rendersSeparatedCategories_filtersStrictly_andGatesNavigability() {
        val localTrack = Song(
            id = MediaId("loc_1"),
            title = "Local Track Only",
            artist = "Darshan",
            album = "Local Album Only",
            durationMs = 150_000L,
            source = SongSource.DEVICE,
            uri = android.net.Uri.parse("file:///loc1.mp3")
        )
        val localAlbum = Album(MediaId("loc_alb_1"), "Darshan Unplugged Local", "Darshan Raval", songCount = 5)
        val localArtist = Artist(MediaId("loc_art_1"), "Darshan Raval", songCount = 6, albumCount = 2)

        val remoteTrack = DiscoveryItem("jiosaavn", "tr_rem_1", "Remote Darshan Track", "Darshan Raval")
        val navigableAlbum = CatalogAlbum("itunes", "it_alb_1", "Darshan Remote Album", "Darshan Raval", trackCount = 8)
        val nonNavigableAlbum = CatalogAlbum("jiosaavn", "jio_alb_1", "Unsupported Album", "Darshan")
        val navigableArtist = CatalogArtist("audius", "au_art_1", "Darshan")
        val nonNavigableArtist = CatalogArtist("jiosaavn", "jio_art_1", "Darshan Jio")

        val expectedAlbumRoute = CatalogCollectionRoute.albumRouteIdOrNull(navigableAlbum)!!
        val expectedArtistRoute = CatalogCollectionRoute.artistRouteIdOrNull(navigableArtist)!!

        var renderedState by mutableStateOf(
            SearchUiState(
                query = "Darshan",
                selectedCategory = SearchCategory.ALL,
                results = listOf(localTrack),
                localAlbums = listOf(localAlbum),
                localArtists = listOf(localArtist),
                onlineResults = listOf(remoteTrack),
                onlineAlbums = listOf(
                    SearchRemoteAlbumResult(navigableAlbum, expectedAlbumRoute, "Apple Music"),
                    SearchRemoteAlbumResult(nonNavigableAlbum, null, "JioSaavn")
                ),
                onlineArtists = listOf(
                    SearchRemoteArtistResult(navigableArtist, expectedArtistRoute, "Audius"),
                    SearchRemoteArtistResult(nonNavigableArtist, null, "JioSaavn")
                )
            )
        )

        val clickedAlbums = mutableListOf<String>()
        val clickedArtists = mutableListOf<String>()
        val activityController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = activityController.get()
        val composeDispatcher = kotlinx.coroutines.test.StandardTestDispatcher()
        val frameClock = androidx.compose.runtime.BroadcastFrameClock()
        val composeScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + composeDispatcher + frameClock
        )
        val recomposer = androidx.compose.runtime.Recomposer(composeScope.coroutineContext)
        var frameTimeNanos = 0L

        fun pumpUi(frames: Int = 4) {
            repeat(frames) {
                Snapshot.sendApplyNotifications()
                composeDispatcher.scheduler.runCurrent()
                frameTimeNanos += 16_000_000L
                frameClock.sendFrame(frameTimeNanos)
                composeDispatcher.scheduler.advanceTimeBy(16L)
                composeDispatcher.scheduler.runCurrent()
                shadowOf(Looper.getMainLooper()).runToEndOfTasks()
                shadowOf(Looper.getMainLooper()).idle()
            }
            activity.allNodes()
        }

        fun clickExact(text: String) {
            val target = checkNotNull(
                activity.allNodes().lastOrNull { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.findAllNodes().any { it.hasExactText(text) }
                }
            ) { "No clickable semantics node with exact text '$text'" }
            target.config[SemanticsActions.OnClick].action?.invoke()
            pumpUi()
        }

        fun clickText(text: String) {
            val target = checkNotNull(
                activity.allNodes().lastOrNull { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.findAllNodes().any { it.hasText(text) }
                }
            ) { "No clickable semantics node containing text '$text'" }
            target.config[SemanticsActions.OnClick].action?.invoke()
            pumpUi()
        }

        try {
            val composeView = androidx.compose.ui.platform.ComposeView(activity)
            composeView.setParentCompositionContext(recomposer)
            composeView.setContent {
                ArcluneTheme {
                    SearchScreenResultsPane(
                        uiState = renderedState,
                        matchingPlaylists = emptyList(),
                        quickQueries = emptyList(),
                        currentPlayingSongId = null,
                        isPlaying = false,
                        horizontalPadding = 0.dp,
                        onSelectCategory = { cat -> renderedState = renderedState.copy(selectedCategory = cat) },
                        onSelectQuickQuery = {},
                        onRetry = {},
                        onPlaySong = {},
                        onLongClickSong = {},
                        onPlayDiscoveryItem = {},
                        onDownloadDiscoveryItem = {},
                        onPlaylistClick = {},
                        onAlbumClick = { clickedAlbums.add(it) },
                        onArtistClick = { clickedArtists.add(it) }
                    )
                }
            }
            activity.setContentView(composeView)
            composeScope.launch { recomposer.runRecomposeAndApplyChanges() }
            composeDispatcher.scheduler.runCurrent()
            pumpUi()

            // Switch to Albums -> only Album items rendered
            clickExact("Albums")
            assertThat(renderedState.selectedCategory).isEqualTo(SearchCategory.ALBUMS)
            val albumTexts = activity.allNodeTexts()
            assertThat(albumTexts).contains("Darshan Unplugged Local")
            assertThat(albumTexts).contains("Darshan Remote Album")
            assertThat(albumTexts).doesNotContain("Local Track Only")
            assertThat(albumTexts).doesNotContain("Remote Darshan Track")

            // Navigable album routes; unsupported album never routes
            clickText("Darshan Remote Album")
            assertThat(clickedAlbums).containsExactly(expectedAlbumRoute)
            assertThat(
                activity.allNodes().firstOrNull { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null &&
                        node.findAllNodes().any { it.hasText("Unsupported Album") }
                }
            ).isNull()

            // Switch to Artists -> only Artist items rendered
            clickExact("Artists")
            assertThat(renderedState.selectedCategory).isEqualTo(SearchCategory.ARTISTS)
            val artistTexts = activity.allNodeTexts()
            assertThat(artistTexts).contains("Darshan Raval")
            assertThat(artistTexts).contains("Darshan")
            assertThat(artistTexts).doesNotContain("Darshan Remote Album")
            assertThat(artistTexts).doesNotContain("Remote Darshan Track")

            clickText("Audius")
            assertThat(clickedArtists).containsExactly(expectedArtistRoute)

            // Switch to Tracks -> only Tracks rendered
            clickExact("Tracks")
            assertThat(renderedState.selectedCategory).isEqualTo(SearchCategory.SONGS)
            val trackTexts = activity.allNodeTexts()
            assertThat(trackTexts).contains("Local Track Only")
            assertThat(trackTexts).contains("Remote Darshan Track")
            assertThat(trackTexts).doesNotContain("Darshan Remote Album")
        } finally {
            recomposer.cancel()
            composeScope.cancel()
            activityController.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun ComponentActivity.allNodes(width: Int = 1080, height: Int = 2400): List<SemanticsNode> {
        val content = findViewById<ViewGroup>(android.R.id.content)
        fun findRoot(v: View): RootForTest? {
            if (v is RootForTest) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    findRoot(v.getChildAt(i))?.let { return it }
                }
            }
            return null
        }
        val root = checkNotNull(findRoot(content)) as View
        root.requestLayout()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        return (root as RootForTest).semanticsOwner.rootSemanticsNode.findAllNodes()
    }

    private fun SemanticsNode.findAllNodes(): List<SemanticsNode> {
        val list = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            list.add(node)
            for (c in node.children) collect(c)
        }
        collect(this)
        return list
    }

    private fun SemanticsNode.hasText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text.contains(expected) }
    }

    private fun SemanticsNode.hasExactText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text == expected }
    }

    private fun ComponentActivity.allNodeTexts(): List<String> =
        allNodes().flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        }

    private fun ComponentActivity.settleUi() {
        repeat(6) {
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
            shadowOf(Looper.getMainLooper()).runToEndOfTasks()
            shadowOf(Looper.getMainLooper()).idle()
            allNodes()
        }
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
        shadowOf(Looper.getMainLooper()).runToEndOfTasks()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ComponentActivity.clickNodeWithText(text: String) {
        val target = checkNotNull(
            allNodes().lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasText(text) }
            }
        ) { "No clickable semantics node containing text '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        settleUi()
    }

    private fun ComponentActivity.clickNodeWithExactText(text: String) {
        val target = checkNotNull(
            allNodes().lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasExactText(text) }
            }
        ) { "No clickable semantics node with exact text '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        settleUi()
    }
}

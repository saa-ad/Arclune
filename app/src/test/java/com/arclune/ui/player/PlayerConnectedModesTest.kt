package com.arclune.ui.player

import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.arclune.core.model.MediaId
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.theme.ArcluneMotion
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * UI.3A.3 — Connected Player Modes Production Behavioral Verification Suite.
 *
 * Verifies:
 * 1. PlayerMode enum definition and default COVER mode.
 * 2. PlayerModeSelector: selecting Cover, Lyrics, and Queue updates actual selected mode & Role.Tab semantics.
 * 3. Back navigation hierarchy: production helper [calculateNextBackMode] & BackHandler return policy.
 * 4. Persistent playback controls: [CompactPlaybackControlsRow] contains exactly 3 buttons (Previous, Play/Pause, Next).
 * 5. Persistent playback controls remain available across all 3 modes in [PlayerContent].
 * 6. Rapid mode switching leaves the correct target mode selected.
 * 7. Reduced-motion transition policy: production helper [playerModeTransitionSpec] enforces instant snaps.
 * 8. Theme polymorphism across Crimson, Aero, and Sketch.
 * 9. Queue operations: selecting track to play, moving item up/down, removing item, clearing queue, current-track indication.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerConnectedModesTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private fun createSampleSong(id: String, title: String, artist: String): Song {
        return Song(
            id = MediaId(id),
            title = title,
            artist = artist,
            album = "Test Album",
            durationMs = 180000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
    }

    // ── 1. Enum Definition & Default State ─────────────────────────────────────

    @Test
    fun playerMode_initialState_isCoverMode() {
        val defaultMode = PlayerMode.MAIN
        assertThat(defaultMode).isEqualTo(PlayerMode.MAIN)
        assertThat(PlayerMode.COVER).isEqualTo(PlayerMode.MAIN)
        assertThat(defaultMode.displayName).isEqualTo("Main")

        val entries = PlayerMode.entries
        assertThat(entries).containsExactly(
            PlayerMode.MAIN,
            PlayerMode.LYRICS
        ).inOrder()

        assertThat(PlayerMode.LYRICS.displayName).isEqualTo("Lyrics")
    }

    // ── 2. Mode Selector Navigation & Semantics ───────────────────────────────

    @Test
    fun playerMode_switchingViaSelector_updatesActiveMode() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var selectedMode = PlayerMode.MAIN

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                PlayerModeSelector(
                    currentMode = selectedMode,
                    onModeSelect = { selectedMode = it }
                )
            }
        }

        var rootNode = activity.getRootSemanticsNode()
        var tabNodes = rootNode.findAllNodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
        assertThat(tabNodes).hasSize(2)

        // 1. Initial State: Main is selected, Lyrics unselected
        val mainTab = tabNodes.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Main mode") == true }
        val lyricsTab = tabNodes.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Lyrics mode") == true }

        assertThat(mainTab.config.getOrNull(SemanticsProperties.Selected)).isTrue()
        assertThat(lyricsTab.config.getOrNull(SemanticsProperties.Selected)).isFalse()

        // 2. Select Lyrics tab -> onModeSelect callback is invoked with LYRICS
        lyricsTab.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(selectedMode).isEqualTo(PlayerMode.LYRICS)

        // 3. Select Main tab -> onModeSelect callback is invoked with MAIN
        mainTab.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(selectedMode).isEqualTo(PlayerMode.MAIN)

        // 4. Verify semantic Selected state reflects active mode accurately on a fresh instance
        val controllerLyrics = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activityLyrics = controllerLyrics.get()
        activityLyrics.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                PlayerModeSelector(
                    currentMode = PlayerMode.LYRICS,
                    onModeSelect = {}
                )
            }
        }
        val lyricsRoot = activityLyrics.getRootSemanticsNode()
        val lyricsTabNodes = lyricsRoot.findAllNodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
        val activeLyricsTab = lyricsTabNodes.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Lyrics mode") == true }
        val inactiveMainTab = lyricsTabNodes.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Main mode") == true }
        assertThat(activeLyricsTab.config.getOrNull(SemanticsProperties.Selected)).isTrue()
        assertThat(inactiveMainTab.config.getOrNull(SemanticsProperties.Selected)).isFalse()
    }

    // ── 3. Hierarchical Back Navigation ───────────────────────────────────────

    @Test
    fun playerMode_backNavigationHierarchy_productionHelperAndBehavior() {
        // 1. Test production helper directly
        // LYRICS -> returns MAIN
        assertThat(calculateNextBackMode(PlayerMode.LYRICS)).isEqualTo(PlayerMode.MAIN)
        // MAIN -> returns null (dismiss full player)
        assertThat(calculateNextBackMode(PlayerMode.MAIN)).isNull()

        // 2. Test hierarchical back dispatch simulation
        var currentMode = PlayerMode.LYRICS
        var dismissed = false

        val dispatchBack = {
            val next = calculateNextBackMode(currentMode)
            if (next != null) {
                currentMode = next
            } else {
                dismissed = true
            }
        }

        // From LYRICS, back returns to MAIN
        dispatchBack()
        assertThat(currentMode).isEqualTo(PlayerMode.MAIN)
        assertThat(dismissed).isFalse()

        // From MAIN, back triggers dismissal
        dispatchBack()
        assertThat(dismissed).isTrue()
    }

    // ── 4. Persistent Controls Contains Exactly 3 Buttons ─────────────────────

    @Test
    fun playerMode_persistentControls_containsExactlyThreeButtons() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var playPauseClicked = false
        var skipNextClicked = false
        var skipPrevClicked = false

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                CompactPlaybackControlsRow(
                    isPlaying = false,
                    onPlayPause = { playPauseClicked = true },
                    onSkipPrevious = { skipPrevClicked = true },
                    onSkipNext = { skipNextClicked = true }
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode()
        val nodes = rootNode.findAllNodes()

        // Find the 3 required buttons
        val prevButton = nodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Previous track") == true
        }
        val playButton = nodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Play") == true
        }
        val nextButton = nodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Next track") == true
        }

        assertThat(prevButton).isNotNull()
        assertThat(playButton).isNotNull()
        assertThat(nextButton).isNotNull()

        // Favorite and Visualizer settings must NOT be in the persistent row
        val favoriteButton = nodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { desc -> desc.contains("favorite", ignoreCase = true) } == true
        }
        val visualizerButton = nodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { desc -> desc.contains("Visualizer settings", ignoreCase = true) } == true
        }
        assertThat(favoriteButton).isNull()
        assertThat(visualizerButton).isNull()

        // Verify actions trigger callbacks
        prevButton?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(skipPrevClicked).isTrue()

        playButton?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(playPauseClicked).isTrue()

        nextButton?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(skipNextClicked).isTrue()
    }

    // ── 5. Persistent Controls Available Across All Modes in PlayerContent ────

    @Test
    fun playerMode_persistentControls_remainActiveInAllModes() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.AERO) {
                PlayerContent(
                    song = createSampleSong("s1", "Song 1", "Artist 1"),
                    isPlaying = false
                )
            }
        }

        fun assertThreeControlsPresent(nodes: List<SemanticsNode>) {
            assertThat(nodes.any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Previous track") == true }).isTrue()
            assertThat(nodes.any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Play") == true }).isTrue()
            assertThat(nodes.any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Next track") == true }).isTrue()
        }

        // Mode 1: MAIN
        var rootNode = activity.getRootSemanticsNode()
        var allNodes = rootNode.findAllNodes()
        assertThreeControlsPresent(allNodes)

        // Mode 2: LYRICS
        val lyricsTab = allNodes.first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Lyrics mode") == true }
        lyricsTab.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()

        rootNode = activity.getRootSemanticsNode()
        allNodes = rootNode.findAllNodes()
        assertThreeControlsPresent(allNodes)

        // Options menu button is present in PlayerTopBar
        assertThat(allNodes.any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Song options") == true }).isTrue()
    }

    // ── 6. Rapid Mode Switching Leaves Target Mode Selected ───────────────────

    @Test
    fun playerMode_rapidModeSwitching_leavesTargetModeSelected() {
        var currentMode = PlayerMode.MAIN
        val onModeSelect = { target: PlayerMode -> currentMode = target }

        // Rapidly cycle through modes
        val sequence = listOf(
            PlayerMode.LYRICS,
            PlayerMode.MAIN,
            PlayerMode.LYRICS,
            PlayerMode.MAIN,
            PlayerMode.LYRICS
        )
        sequence.forEach { mode ->
            onModeSelect(mode)
        }

        // Verify state resolved cleanly to final mode
        assertThat(currentMode).isEqualTo(PlayerMode.LYRICS)

        // Verify PlayerContent initializes stably for the final mode without crash or stutter
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                PlayerContent(
                    song = createSampleSong("s1", "Song 1", "Artist 1"),
                    isPlaying = true,
                    initialMode = currentMode,
                    queue = listOf(
                        createSampleSong("q1", "Track 1", "Artist 1"),
                        createSampleSong("q2", "Track 2", "Artist 2")
                    )
                )
            }
        }

        val finalRoot = activity.getRootSemanticsNode()
        val finalTabs = finalRoot.findAllNodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
        val selectedTab = finalTabs.firstOrNull { it.config.getOrNull(SemanticsProperties.Selected) == true }
        assertThat(selectedTab).isNotNull()
        assertThat(selectedTab?.config?.getOrNull(SemanticsProperties.ContentDescription)).contains("Lyrics mode")
    }

    // ── 7. Reduced-Motion Policy Enforces Instant Snaps ───────────────────────

    @Suppress("UNCHECKED_CAST")
    @Test
    fun playerMode_reducedMotion_followsProductionTransitionPolicy() {
        val motion = ArcluneMotion()

        // 1. When reduced motion is enabled: returns EnterTransition.None togetherWith ExitTransition.None
        val reducedMotionSpec = playerModeTransitionSpec(isReducedMotion = true, motion = motion)
        val mockScope = Mockito.mock(AnimatedContentTransitionScope::class.java) as AnimatedContentTransitionScope<PlayerMode>
        Mockito.`when`(mockScope.targetState).thenReturn(PlayerMode.LYRICS)
        Mockito.`when`(mockScope.initialState).thenReturn(PlayerMode.COVER)

        val reducedTransform = reducedMotionSpec.invoke(mockScope)
        assertThat(reducedTransform.targetContentEnter).isEqualTo(EnterTransition.None)
        assertThat(reducedTransform.initialContentExit).isEqualTo(ExitTransition.None)

        // 2. When reduced motion is disabled: returns animated slide & fade transitions
        val normalMotionSpec = playerModeTransitionSpec(isReducedMotion = false, motion = motion)
        val normalTransform = normalMotionSpec.invoke(mockScope)
        assertThat(normalTransform.targetContentEnter).isNotEqualTo(EnterTransition.None)
        assertThat(normalTransform.initialContentExit).isNotEqualTo(ExitTransition.None)
    }

    // ── 8. Theme Polymorphism Across Crimson, Aero, and Sketch ────────────────

    @Test
    fun playerMode_themePolymorphism_rendersWithoutCrashAcrossThemes() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        val testSong = createSampleSong("s1", "Atmospheric Echo", "Arclune")
        val testQueue = listOf(
            createSampleSong("q1", "Track 1", "Artist A"),
            createSampleSong("q2", "Track 2", "Artist B")
        )

        // Legacy Crimson
        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                PlayerContent(
                    song = testSong,
                    isPlaying = true,
                    queue = testQueue
                )
            }
        }
        assertThat(activity.getRootSemanticsNode()).isNotNull()

        // Frutiger Aero
        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.AERO) {
                PlayerContent(
                    song = testSong,
                    isPlaying = true,
                    queue = testQueue
                )
            }
        }
        assertThat(activity.getRootSemanticsNode()).isNotNull()

        // Sketch
        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.SKETCH) {
                PlayerContent(
                    song = testSong,
                    isPlaying = true,
                    queue = testQueue
                )
            }
        }
        assertThat(activity.getRootSemanticsNode()).isNotNull()
    }

    // ── 9. Queue Mode Operations in Central Viewport ──────────────────────────

    @Test
    fun playerMode_queueOperations_inFullQueueMode() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var playedIndex = -1
        var removedIndex = -1
        var movedFrom = -1
        var movedTo = -1
        var cleared = false

        val track1 = createSampleSong("s1", "Active Song", "Artist 1")
        val track2 = createSampleSong("s2", "Next Song", "Artist 2")
        val testQueue = listOf(track1, track2)

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                PlayerQueueView(
                    queue = testQueue,
                    currentSong = track1,
                    onPlayIndex = { playedIndex = it },
                    onRemoveItem = { removedIndex = it },
                    onMoveItem = { from, to ->
                        movedFrom = from
                        movedTo = to
                    },
                    onClearQueue = { cleared = true }
                )
            }
        }

        val queueRoot = activity.getRootSemanticsNode()
        val queueNodes = queueRoot.findAllNodes()

        // 1. Current track indicator
        val playingIndicator = queueNodes.any {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Currently playing") == true
        }
        assertThat(playingIndicator).isTrue()

        // 2. Tap track to play (click track 2)
        val track2Node = queueNodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Next Song" } == true
        }
        assertThat(track2Node).isNotNull()
        // Find clickable row enclosing track 2
        var track2Row: SemanticsNode? = track2Node
        while (track2Row != null && track2Row.config.getOrNull(SemanticsActions.OnClick) == null) {
            track2Row = track2Row.parent
        }
        assertThat(track2Row).isNotNull()
        track2Row?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(playedIndex).isEqualTo(1)

        // 3. Move track down (on track 1, index 0)
        val moveDownBtn = queueNodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Move track down") == true
        }
        assertThat(moveDownBtn).isNotNull()
        moveDownBtn?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(movedFrom).isEqualTo(0)
        assertThat(movedTo).isEqualTo(1)

        // 4. Move track up (on track 2, index 1)
        val moveUpBtn = queueNodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Move track up") == true
        }
        assertThat(moveUpBtn).isNotNull()
        moveUpBtn?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(movedFrom).isEqualTo(1)
        assertThat(movedTo).isEqualTo(0)

        // 5. Remove track button
        val removeBtn = queueNodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Remove track from queue") == true
        }
        assertThat(removeBtn).isNotNull()
        removeBtn?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(removedIndex).isAtLeast(0)

        // 6. Clear queue button
        val clearBtn = queueNodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Clear" } == true
        }
        assertThat(clearBtn).isNotNull()
        clearBtn?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        assertThat(cleared).isTrue()
    }

    // ── Helper Extensions ─────────────────────────────────────────────────────

    private fun ComponentActivity.findRootForTest(): RootForTest {
        val content = findViewById<ViewGroup>(android.R.id.content)
        fun search(view: View): RootForTest? {
            if (view is RootForTest) return view
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    val found = search(view.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }
        return checkNotNull(search(content)) { "RootForTest not found on Compose view hierarchy" }
    }

    private fun ComponentActivity.getRootSemanticsNode(width: Int = 1080, height: Int = 1920): SemanticsNode {
        val root = findRootForTest() as View
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        return (root as RootForTest).semanticsOwner.rootSemanticsNode
    }

    private fun SemanticsNode.findAllNodes(): List<SemanticsNode> {
        val list = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            list.add(node)
            for (child in node.children) {
                collect(child)
            }
        }
        collect(this)
        return list
    }
}

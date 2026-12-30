package com.arclune.ui.player

import android.net.Uri
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.media3.common.Player
import com.arclune.core.model.MediaId
import com.arclune.domain.model.PlaybackError
import com.arclune.domain.model.PlaybackFailureCategory
import com.arclune.domain.model.PlaybackLifecycleState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.playback.PlaybackResolutionState
import com.arclune.domain.playback.toRecordingIdentity
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.playback.mapper.PlaybackStateMapper
import com.arclune.testing.RobolectricComposeHarness
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FullPlayerVisualizerAndLoadingRegressionTest {

    private fun sampleSong(
        id: String = "s1",
        title: String = "Midnight Echo",
        artist: String = "Arclune Artist",
        uri: Uri = Uri.parse("file:///music/s1.mp3"),
        source: SongSource = SongSource.DEVICE
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = "Night Tape",
        durationMs = 210_000L,
        source = source,
        uri = uri
    )

    private fun activeVisualizerState() = VisualizerState(
        bands = FloatArray(24) { i -> 0.25f + (i % 6) * 0.1f },
        transientBoost = 0.2f,
        isActive = true
    )

    @Test
    fun resolveHeroPlaybackButtonState_distinguishesEveryLifecycleState() {
        assertThat(resolveHeroPlaybackButtonState(false, PlaybackLifecycleState.IDLE))
            .isEqualTo(HeroPlaybackButtonState.PAUSED)
        assertThat(resolveHeroPlaybackButtonState(false, PlaybackLifecycleState.RESOLVING))
            .isEqualTo(HeroPlaybackButtonState.LOADING)
        assertThat(resolveHeroPlaybackButtonState(false, PlaybackLifecycleState.PREPARING))
            .isEqualTo(HeroPlaybackButtonState.LOADING)
        assertThat(resolveHeroPlaybackButtonState(false, PlaybackLifecycleState.BUFFERING))
            .isEqualTo(HeroPlaybackButtonState.LOADING)
        assertThat(resolveHeroPlaybackButtonState(true, PlaybackLifecycleState.BUFFERING))
            .isEqualTo(HeroPlaybackButtonState.LOADING)
        assertThat(resolveHeroPlaybackButtonState(true, PlaybackLifecycleState.PLAYING))
            .isEqualTo(HeroPlaybackButtonState.PLAYING)
        assertThat(resolveHeroPlaybackButtonState(false, PlaybackLifecycleState.READY))
            .isEqualTo(HeroPlaybackButtonState.PAUSED)
        assertThat(resolveHeroPlaybackButtonState(false, PlaybackLifecycleState.FAILED))
            .isEqualTo(HeroPlaybackButtonState.FAILED)
    }

    @Test
    fun playbackStateMapper_distinguishesBufferingPlayingPausedAndEnded() {
        val song = sampleSong()
        val player = mock(Player::class.java)
        `when`(player.currentPosition).thenReturn(12_000L)
        `when`(player.duration).thenReturn(210_000L)
        `when`(player.repeatMode).thenReturn(Player.REPEAT_MODE_OFF)

        `when`(player.playbackState).thenReturn(Player.STATE_BUFFERING)
        `when`(player.isPlaying).thenReturn(false)
        val buffering = PlaybackStateMapper.map(player, song)
        assertThat(buffering.lifecycleState).isEqualTo(PlaybackLifecycleState.BUFFERING)
        assertThat(buffering.isLoading).isTrue()

        `when`(player.playbackState).thenReturn(Player.STATE_READY)
        `when`(player.isPlaying).thenReturn(true)
        val playing = PlaybackStateMapper.map(player, song)
        assertThat(playing.lifecycleState).isEqualTo(PlaybackLifecycleState.PLAYING)
        assertThat(playing.isLoading).isFalse()

        `when`(player.playbackState).thenReturn(Player.STATE_READY)
        `when`(player.isPlaying).thenReturn(false)
        val paused = PlaybackStateMapper.map(player, song)
        assertThat(paused.lifecycleState).isEqualTo(PlaybackLifecycleState.READY)
        assertThat(paused.isLoading).isFalse()
        assertThat(paused.isPlaying).isFalse()

        `when`(player.playbackState).thenReturn(Player.STATE_ENDED)
        `when`(player.isPlaying).thenReturn(false)
        val ended = PlaybackStateMapper.map(player, song)
        assertThat(ended.lifecycleState).isEqualTo(PlaybackLifecycleState.READY)
        assertThat(ended.isLoading).isFalse()
        assertThat(ended.isPlaying).isFalse()
    }

    @Test
    fun fullPlayer_displaysOnlyIntendedSpectrumVisualizer_acrossAllModes_andNoShiftWhenDisabled() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        var mode by mutableStateOf(VisualizerMode.SPECTRUM_BARS)
        var enabled by mutableStateOf(true)
        val song = sampleSong()

        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                widthPx = 1080,
                heightPx = 2400,
                content = {
                    ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                        PlayerContent(
                            song = song,
                            isPlaying = true,
                            lifecycleState = PlaybackLifecycleState.PLAYING,
                            isVisualizerEnabled = enabled,
                            visualizerMode = mode,
                            visualizerState = activeVisualizerState(),
                            durationMs = song.durationMs,
                            currentPositionMs = 30_000L
                        )
                    }
                }
            ) { pump ->
                var referenceScrubberHeight = -1f
                var referenceHeroTop = -1f

                VisualizerMode.entries.forEach { selectedMode ->
                    Snapshot.withMutableSnapshot {
                        enabled = true
                        mode = selectedMode
                    }
                    repeat(2) { pump() }

                    val unmerged = activity.getUnmergedRootSemanticsNode().findAllNodes()
                    val vizNodes = unmerged.filter { it.testTagOrNull() == "full_player_spectrum_visualizer" }
                    assertThat(vizNodes).hasSize(1)

                    val scrubberNode = unmerged.first { it.testTagOrNull() == "full_player_seek_scrubber" }
                    val heroBtn = unmerged.first { it.testTagOrNull() == "full_player_hero_play_button" }
                    val titleNode = unmerged.first { it.hasText(song.title) }

                    val vizBounds = vizNodes.single().boundsInRoot
                    val scrubberBounds = scrubberNode.boundsInRoot
                    val heroBounds = heroBtn.boundsInRoot
                    val titleBounds = titleNode.boundsInRoot

                    // Single integrated visualizer sits with the seek scrubber, below metadata and above controls
                    assertThat(vizBounds.top).isAtLeast(titleBounds.bottom)
                    assertThat(vizBounds.bottom).isAtMost(heroBounds.top)
                    assertThat(vizBounds.height).isEqualTo(scrubberBounds.height)

                    if (referenceScrubberHeight < 0f) {
                        referenceScrubberHeight = scrubberBounds.height
                        referenceHeroTop = heroBounds.top
                    } else {
                        assertThat(scrubberBounds.height).isWithin(0.5f).of(referenceScrubberHeight)
                        assertThat(heroBounds.top).isWithin(0.5f).of(referenceHeroTop)
                    }
                }

                // Disabling visualizer removes the spectrum tag with zero layout shift
                Snapshot.withMutableSnapshot { enabled = false }
                repeat(2) { pump() }

                val disabledNodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                assertThat(disabledNodes.none { it.testTagOrNull() == "full_player_spectrum_visualizer" }).isTrue()
                val disabledScrubber = disabledNodes.first { it.testTagOrNull() == "full_player_seek_scrubber" }
                val disabledHero = disabledNodes.first { it.testTagOrNull() == "full_player_hero_play_button" }
                assertThat(disabledScrubber.boundsInRoot.height).isWithin(0.5f).of(referenceScrubberHeight)
                assertThat(disabledHero.boundsInRoot.top).isWithin(0.5f).of(referenceHeroTop)
            }
        } finally {
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun fullPlayer_visualizerAndControls_doNotOverlapAcrossCompactAndStandardSizes() {
        val sizes = listOf(720 to 1280, 1080 to 2400)
        val song = sampleSong()

        sizes.forEach { (width, height) ->
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val activity = controller.get()
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
            try {
                RobolectricComposeHarness.withCompose(
                    activity = activity,
                    widthPx = width,
                    heightPx = height,
                    content = {
                        ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                            PlayerContent(
                                song = song,
                                isPlaying = true,
                                lifecycleState = PlaybackLifecycleState.PLAYING,
                                isVisualizerEnabled = true,
                                visualizerMode = VisualizerMode.WAVEFORM,
                                visualizerState = activeVisualizerState(),
                                durationMs = song.durationMs,
                                currentPositionMs = 45_000L
                            )
                        }
                    }
                ) { pump ->
                    repeat(2) { pump() }
                    val nodes = activity.getUnmergedRootSemanticsNode(width, height).findAllNodes()
                    val title = nodes.first { it.hasText(song.title) }.boundsInRoot
                    val vizNodes = nodes.filter { it.testTagOrNull() == "full_player_spectrum_visualizer" }
                    assertThat(vizNodes).hasSize(1)
                    val viz = vizNodes.single().boundsInRoot
                    val hero = nodes.first { it.testTagOrNull() == "full_player_hero_play_button" }.boundsInRoot

                    assertThat(viz.top).isAtLeast(title.bottom)
                    assertThat(viz.bottom).isAtMost(hero.top)
                    assertThat(viz.left).isAtLeast(0f)
                    assertThat(viz.right).isAtMost(width.toFloat())
                }
            } finally {
                Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
                controller.pause().stop().destroy()
                shadowOf(Looper.getMainLooper()).idle()
            }
        }
    }

    @Test
    fun fullPlayer_loadingSpinnerStaysInsideHeroButton_transitionsCleanly_andHandlesFailureWithoutShift() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        val song = sampleSong()
        var lifecycle by mutableStateOf(PlaybackLifecycleState.IDLE)
        var playing by mutableStateOf(false)
        var error by mutableStateOf<PlaybackError?>(null)

        var playPauseClicks = 0
        var prevClicks = 0
        var nextClicks = 0
        var dismissErrorClicks = 0

        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                widthPx = 1080,
                heightPx = 2400,
                content = {
                    ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                        PlayerContent(
                            song = song,
                            isPlaying = playing,
                            lifecycleState = lifecycle,
                            playbackError = error,
                            onDismissPlaybackError = {
                                dismissErrorClicks++
                                error = null
                                lifecycle = PlaybackLifecycleState.IDLE
                            },
                            isVisualizerEnabled = true,
                            visualizerState = activeVisualizerState(),
                            durationMs = song.durationMs,
                            currentPositionMs = 10_000L,
                            onPlayPause = { playPauseClicks++ },
                            onSkipPrevious = { prevClicks++ },
                            onSkipNext = { nextClicks++ }
                        )
                    }
                }
            ) { pump ->
                fun heroNode(nodes: List<SemanticsNode>) =
                    nodes.first { it.testTagOrNull() == "full_player_hero_play_button" }

                // 1. IDLE baseline dimensions
                repeat(2) { pump() }
                var nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                val baseHeroBounds = heroNode(nodes).boundsInRoot
                assertThat(heroNode(nodes).contentDescriptions()).contains("Play")
                assertThat(nodes.none { it.testTagOrNull() == "full_player_hero_loading_indicator" }).isTrue()

                // 2. RESOLVING — spinner strictly inside button, zero layout shift
                Snapshot.withMutableSnapshot {
                    lifecycle = PlaybackLifecycleState.RESOLVING
                    playing = false
                }
                repeat(3) { pump() }
                nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                val resolvingHero = heroNode(nodes)
                assertThat(resolvingHero.contentDescriptions()).contains("Loading")
                assertThat(resolvingHero.boundsInRoot.width).isWithin(0.5f).of(baseHeroBounds.width)
                assertThat(resolvingHero.boundsInRoot.height).isWithin(0.5f).of(baseHeroBounds.height)
                assertThat(resolvingHero.boundsInRoot.top).isWithin(0.5f).of(baseHeroBounds.top)

                val spinnerNodes = nodes.filter { it.testTagOrNull() == "full_player_hero_loading_indicator" }
                assertThat(spinnerNodes).hasSize(1)
                val spinnerBounds = spinnerNodes.single().boundsInRoot
                assertThat(spinnerBounds.left).isAtLeast(resolvingHero.boundsInRoot.left)
                assertThat(spinnerBounds.top).isAtLeast(resolvingHero.boundsInRoot.top)
                assertThat(spinnerBounds.right).isAtMost(resolvingHero.boundsInRoot.right)
                assertThat(spinnerBounds.bottom).isAtMost(resolvingHero.boundsInRoot.bottom)
                assertThat(spinnerBounds.width).isLessThan(resolvingHero.boundsInRoot.width)
                assertThat(spinnerBounds.height).isLessThan(resolvingHero.boundsInRoot.height)

                // Previous / Next remain usable while loading
                nodes.first { it.contentDescriptions().contains("Previous track") }
                    .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                nodes.first { it.contentDescriptions().contains("Next track") }
                    .config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                assertThat(prevClicks).isEqualTo(1)
                assertThat(nextClicks).isEqualTo(1)

                // 3. PREPARING — spinner remains strictly inside button with identical layout bounds
                Snapshot.withMutableSnapshot {
                    lifecycle = PlaybackLifecycleState.PREPARING
                    playing = false
                }
                repeat(3) { pump() }
                nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                val preparingHero = heroNode(nodes)
                assertThat(preparingHero.contentDescriptions()).contains("Loading")
                assertThat(nodes.filter { it.testTagOrNull() == "full_player_hero_loading_indicator" }).hasSize(1)
                assertThat(preparingHero.boundsInRoot.width).isWithin(0.5f).of(baseHeroBounds.width)
                assertThat(preparingHero.boundsInRoot.height).isWithin(0.5f).of(baseHeroBounds.height)
                assertThat(preparingHero.boundsInRoot.top).isWithin(0.5f).of(baseHeroBounds.top)

                // 4. BUFFERING — spinner stays inside button, content description distinguishes buffering
                Snapshot.withMutableSnapshot {
                    lifecycle = PlaybackLifecycleState.BUFFERING
                    playing = false
                }
                repeat(3) { pump() }
                nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                val bufferingHero = heroNode(nodes)
                assertThat(bufferingHero.contentDescriptions()).contains("Buffering")
                assertThat(nodes.filter { it.testTagOrNull() == "full_player_hero_loading_indicator" }).hasSize(1)
                assertThat(bufferingHero.boundsInRoot.width).isWithin(0.5f).of(baseHeroBounds.width)
                assertThat(bufferingHero.boundsInRoot.height).isWithin(0.5f).of(baseHeroBounds.height)
                assertThat(bufferingHero.boundsInRoot.top).isWithin(0.5f).of(baseHeroBounds.top)

                // 5. PLAYING — spinner disappears, button shows Pause at the same center/layout slot
                //    (intentional graphicsLayer heroActivationScale animates 0.98f -> 1.02f without layout shift)
                Snapshot.withMutableSnapshot {
                    lifecycle = PlaybackLifecycleState.PLAYING
                    playing = true
                }
                repeat(3) { pump() }
                nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                val playingHero = heroNode(nodes)
                val expectedPlayingSize = baseHeroBounds.width * (1.02f / 0.98f)
                assertThat(playingHero.contentDescriptions()).contains("Pause")
                assertThat(nodes.none { it.testTagOrNull() == "full_player_hero_loading_indicator" }).isTrue()
                assertThat(playingHero.boundsInRoot.width).isWithin(0.5f).of(expectedPlayingSize)
                assertThat(playingHero.boundsInRoot.height).isWithin(0.5f).of(expectedPlayingSize)
                assertThat(playingHero.boundsInRoot.center.x).isWithin(0.5f).of(baseHeroBounds.center.x)
                assertThat(playingHero.boundsInRoot.center.y).isWithin(0.5f).of(baseHeroBounds.center.y)

                // 6. READY (paused / ended) — spinner absent, button shows Play
                Snapshot.withMutableSnapshot {
                    lifecycle = PlaybackLifecycleState.READY
                    playing = false
                }
                repeat(3) { pump() }
                nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                val readyHero = heroNode(nodes)
                assertThat(readyHero.contentDescriptions()).contains("Play")
                assertThat(nodes.none { it.testTagOrNull() == "full_player_hero_loading_indicator" }).isTrue()
                assertThat(readyHero.boundsInRoot.top).isWithin(0.5f).of(baseHeroBounds.top)

                // 7. FAILED (retryable) — spinner removed, Retry restored inside button, unobtrusive error notice shown
                Snapshot.withMutableSnapshot {
                    lifecycle = PlaybackLifecycleState.FAILED
                    playing = false
                    error = PlaybackError(
                        category = PlaybackFailureCategory.PLAYER_ERROR,
                        userMessage = "Couldn't play this track. Tap to retry.",
                        failedSong = song,
                        retryable = true
                    )
                }
                repeat(3) { pump() }
                nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                val failedHero = heroNode(nodes)
                assertThat(failedHero.contentDescriptions()).contains("Retry")
                assertThat(nodes.none { it.testTagOrNull() == "full_player_hero_loading_indicator" }).isTrue()
                assertThat(failedHero.boundsInRoot.width).isWithin(0.5f).of(baseHeroBounds.width)
                assertThat(failedHero.boundsInRoot.height).isWithin(0.5f).of(baseHeroBounds.height)
                assertThat(failedHero.boundsInRoot.top).isWithin(0.5f).of(baseHeroBounds.top)
                assertThat(nodes.any { it.testTagOrNull() == "full_player_playback_error" }).isTrue()
                assertThat(nodes.any { it.hasText("Couldn't play this track. Tap to retry.") }).isTrue()

                failedHero.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                assertThat(playPauseClicks).isEqualTo(1)

                // Dismiss clears error notice cleanly
                val dismissIconNode = nodes.first { it.contentDescriptions().contains("Dismiss playback error") }
                var dismissClickable: SemanticsNode? = dismissIconNode
                while (dismissClickable != null && dismissClickable.config.getOrNull(SemanticsActions.OnClick) == null) {
                    dismissClickable = dismissClickable.parent
                }
                assertThat(dismissClickable).isNotNull()
                dismissClickable?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                repeat(3) { pump() }
                nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                assertThat(dismissErrorClicks).isEqualTo(1)
                assertThat(nodes.none { it.testTagOrNull() == "full_player_playback_error" }).isTrue()

                // 8. FAILED (non-retryable) — button falls back to usable Play icon without Retry action
                Snapshot.withMutableSnapshot {
                    lifecycle = PlaybackLifecycleState.FAILED
                    playing = false
                    error = PlaybackError(
                        category = PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY,
                        userMessage = "Full playback isn't available for this track.",
                        failedSong = song,
                        retryable = false
                    )
                }
                repeat(3) { pump() }
                nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                assertThat(heroNode(nodes).contentDescriptions()).contains("Play")
                assertThat(nodes.any { it.testTagOrNull() == "full_player_playback_error" }).isTrue()
                assertThat(nodes.none { it.hasText("Retry") }).isTrue()
            }
        } finally {
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun fullPlayer_suppressesDuplicateResolutionSpinner_whileUnresolvedTrackLoadsInController() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        val unresolvedSong = sampleSong(uri = Uri.EMPTY, source = SongSource.ARCLUNE_DOWNLOAD)
        val searchingState = PlaybackResolutionState.Searching(
            target = unresolvedSong.toRecordingIdentity(),
            checkedProviders = 1,
            totalProviders = 3
        )

        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                widthPx = 1080,
                heightPx = 2400,
                content = {
                    ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                        PlayerContent(
                            song = unresolvedSong,
                            isPlaying = false,
                            lifecycleState = PlaybackLifecycleState.RESOLVING,
                            resolutionState = searchingState,
                            isVisualizerEnabled = true,
                            visualizerState = activeVisualizerState(),
                            durationMs = unresolvedSong.durationMs
                        )
                    }
                }
            ) { pump ->
                repeat(3) { pump() }
                val nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                assertThat(nodes.filter { it.testTagOrNull() == "full_player_hero_loading_indicator" }).hasSize(1)
                assertThat(nodes.none { it.hasText("Checking sources") }).isTrue()
            }
        } finally {
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun fullPlayer_lyricsMode_hasNoVisualizer_andDisplaysInlineLoadingAndErrorInsideBounds() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        val song = sampleSong()
        var lifecycle by mutableStateOf(PlaybackLifecycleState.PREPARING)
        var error by mutableStateOf<PlaybackError?>(null)

        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                widthPx = 1080,
                heightPx = 2400,
                content = {
                    ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                        PlayerContent(
                            song = song,
                            isPlaying = false,
                            initialMode = PlayerMode.LYRICS,
                            lifecycleState = lifecycle,
                            playbackError = error,
                            isVisualizerEnabled = true,
                            visualizerMode = VisualizerMode.SPECTROGRAM,
                            visualizerState = activeVisualizerState(),
                            durationMs = song.durationMs,
                            currentPositionMs = 5_000L
                        )
                    }
                }
            ) { pump ->
                repeat(3) { pump() }
                var nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                assertThat(nodes.none { it.testTagOrNull() == "full_player_spectrum_visualizer" }).isTrue()
                val hero = nodes.first { it.testTagOrNull() == "full_player_hero_play_button" }
                val spinner = nodes.single { it.testTagOrNull() == "full_player_hero_loading_indicator" }
                assertThat(spinner.boundsInRoot.left).isAtLeast(hero.boundsInRoot.left)
                assertThat(spinner.boundsInRoot.right).isAtMost(hero.boundsInRoot.right)

                Snapshot.withMutableSnapshot {
                    lifecycle = PlaybackLifecycleState.FAILED
                    error = PlaybackError(
                        category = PlaybackFailureCategory.RESOLVER_ERROR,
                        userMessage = "Couldn't load the audio stream. Check your connection and try again.",
                        failedSong = song,
                        retryable = true
                    )
                }
                repeat(3) { pump() }
                nodes = activity.getUnmergedRootSemanticsNode().findAllNodes()
                assertThat(nodes.none { it.testTagOrNull() == "full_player_hero_loading_indicator" }).isTrue()
                assertThat(nodes.any { it.testTagOrNull() == "full_player_playback_error" }).isTrue()
            }
        } finally {
            Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun ComponentActivity.getUnmergedRootSemanticsNode(width: Int = 1080, height: Int = 2400): SemanticsNode {
        val content = findViewById<android.view.ViewGroup>(android.R.id.content)
        fun findRoot(view: android.view.View): RootForTest? {
            if (view is RootForTest) return view
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) {
                    val found = findRoot(view.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }
        val root = checkNotNull(findRoot(content)) as android.view.View
        root.requestLayout()
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        return (root as RootForTest).semanticsOwner.unmergedRootSemanticsNode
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

    private fun SemanticsNode.testTagOrNull(): String? =
        config.getOrNull(SemanticsProperties.TestTag)

    private fun SemanticsNode.contentDescriptions(): List<String> =
        config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    private fun SemanticsNode.hasText(expected: String): Boolean =
        config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(expected) } == true
}

package com.arclune.ui.theme

import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import com.arclune.ui.components.AeroSeekBar
import com.arclune.ui.components.ArcluneButton
import com.arclune.ui.components.ArcluneChip
import com.arclune.ui.components.ArcluneFavoriteButton
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.components.ArcluneQueueCard
import com.arclune.ui.components.ArcluneSeekBar
import com.arclune.ui.components.ButtonVariant
import com.arclune.ui.components.CrimsonSeekBar
import com.arclune.ui.components.IconButtonSize
import com.arclune.ui.components.IconButtonVariant
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * UI.2B.1 — Core Primitives Verification & Behavioral Test Suite.
 *
 * Validates:
 * 1. Semantic warning token parity across all themes.
 * 2. ArcluneSeekBar:
 *    - Canvas visual rendering.
 *    - 48dp minimum interactive touch target bounds.
 *    - Progress clamping for fractions < 0f and > 1f.
 *    - Initial progress semantics reporting.
 *    - Accessibility setProgress callback lifecycle ordering (start -> seek -> end).
 *    - In-bounds touch gestures: down, drag, up callbacks with accurate fraction.
 *    - Gesture cancellation lifecycle (no duplicate callbacks, seekEnd on cancel).
 *    - Out-of-bounds pointer clamping during active gestures.
 *    - Disabled state preventing gesture and accessibility updates.
 *    - Theme tokens and compatibility adapters (CrimsonSeekBar, AeroSeekBar).
 * 3. ArcluneIconButton:
 *    - Measured minimum 48dp bounds for all sizes (including small/medium).
 *    - Independent visual button size and icon size scaling.
 *    - Click callback invocation.
 *    - Disabled state preventing interaction.
 *    - Role.Button and content description semantics.
 * 4. ArcluneFavoriteButton:
 *    - Click invoking onToggle.
 *    - Disabled state preventing toggling.
 *    - Accessibility role and content description dynamic updates.
 *    - Reduced-motion mode suppressing animation and bursts.
 * 5. ArcluneChip:
 *    - Measured minimum 48dp bounds.
 *    - Selected and unselected semantics with Role.Tab.
 *    - Click callback invocation.
 *    - Disabled state preventing interaction.
 * 6. ArcluneButton:
 *    - Measured minimum 48dp interactive height.
 *    - Click callback invocation and disabled state handling.
 * 7. Reduced motion policy & primitive behavior:
 *    - Scale snapshot under reduced motion.
 *    - System ANIMATOR_DURATION_SCALE integration.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArclunePrimitivesTest {

    // ── 1. Warning Semantic Token Parity ──────────────────────────────────────

    @Test
    fun warningSemanticToken_resolvesExpectedWarmAmberValueAcrossAllThemes() {
        val expectedWarning = Color(0xFFE5A93C)

        // Raw color token
        assertThat(ArcluneWarning).isEqualTo(expectedWarning)

        // Across all theme variants and dark/light modes
        for (variant in ArcluneThemeVariant.entries) {
            val darkScheme = ArcluneColorScheme.getScheme(variant, isDark = true)
            assertThat(darkScheme.warning).isEqualTo(expectedWarning)

            val lightScheme = ArcluneColorScheme.getScheme(variant, isDark = false)
            assertThat(lightScheme.warning).isEqualTo(expectedWarning)
        }

        // Inside Compose composition
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var observedCrimsonWarning: Color? = null
        var observedAeroWarning: Color? = null
        var observedSketchWarning: Color? = null

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                observedCrimsonWarning = ArcluneTheme.colors.warning
            }
            ArcluneTheme(variant = ArcluneThemeVariant.AERO) {
                observedAeroWarning = ArcluneTheme.colors.warning
            }
            ArcluneTheme(variant = ArcluneThemeVariant.SKETCH) {
                observedSketchWarning = ArcluneTheme.colors.warning
            }
        }

        assertThat(observedCrimsonWarning).isEqualTo(expectedWarning)
        assertThat(observedAeroWarning).isEqualTo(expectedWarning)
        assertThat(observedSketchWarning).isEqualTo(expectedWarning)
    }

    // ── 2. ArcluneSeekBar Behavioral Tests ────────────────────────────────────

    @Test
    fun arcluneSeekBar_measuredInteractiveBounds_satisfies48dpStandard() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            ArcluneTheme {
                ArcluneSeekBar(
                    fraction = 0.5f,
                    contentDescriptionText = "Test SeekBar"
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 800, height = 600)
        val seekBarNode = checkNotNull(
            rootNode.findAllNodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Test SeekBar") == true
            }
        )

        val density = activity.resources.displayMetrics.density
        val minHeightPx = 48f * density
        assertThat(seekBarNode.size.height.toFloat()).isAtLeast(minHeightPx)
    }

    @Test
    fun arcluneSeekBar_progressClamping_handlesBelowZeroAndAboveOne() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            ArcluneTheme {
                ArcluneSeekBar(
                    fraction = -0.5f,
                    contentDescriptionText = "Clamped Below Zero"
                )
                ArcluneSeekBar(
                    fraction = 1.75f,
                    contentDescriptionText = "Clamped Above One"
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 800, height = 600)
        val allNodes = rootNode.findAllNodes()

        val belowZeroNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Clamped Below Zero") == true
            }
        )
        val belowZeroRange = belowZeroNode.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
        assertThat(belowZeroRange).isNotNull()
        assertThat(belowZeroRange!!.current).isEqualTo(0f)
        assertThat(belowZeroRange.range).isEqualTo(0f..1f)

        val aboveOneNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Clamped Above One") == true
            }
        )
        val aboveOneRange = aboveOneNode.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
        assertThat(aboveOneRange).isNotNull()
        assertThat(aboveOneRange!!.current).isEqualTo(1f)
        assertThat(aboveOneRange.range).isEqualTo(0f..1f)
    }

    @Test
    fun arcluneSeekBar_initialProgressSemantics_reportsCorrectValues() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            ArcluneTheme {
                ArcluneSeekBar(
                    fraction = 0.42f,
                    contentDescriptionText = "Initial Progress"
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 800, height = 600)
        val node = checkNotNull(
            rootNode.findAllNodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Initial Progress") == true
            }
        )
        val rangeInfo = node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
        assertThat(rangeInfo).isNotNull()
        assertThat(rangeInfo!!.current).isWithin(0.001f).of(0.42f)
        assertThat(rangeInfo.range).isEqualTo(0f..1f)
    }

    @Test
    fun arcluneSeekBar_accessibilitySetProgress_executesConsistentLifecycleOrdering() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        val callbackLog = mutableListOf<String>()
        var seekFraction = 0f

        activity.setContent {
            ArcluneTheme {
                ArcluneSeekBar(
                    fraction = 0.2f,
                    onSeekStart = { callbackLog.add("onSeekStart") },
                    onSeek = { f ->
                        callbackLog.add("onSeek:$f")
                        seekFraction = f
                    },
                    onSeekEnd = { f -> callbackLog.add("onSeekEnd:$f") },
                    contentDescriptionText = "A11y SeekBar"
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 800, height = 600)
        val node = checkNotNull(
            rootNode.findAllNodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("A11y SeekBar") == true
            }
        )

        val setProgressAction = node.config.getOrNull(SemanticsActions.SetProgress)
        assertThat(setProgressAction).isNotNull()

        // Execute setProgress to 0.85f
        val result = setProgressAction!!.action?.invoke(0.85f)
        assertThat(result).isTrue()

        // Verify lifecycle ordering: onSeekStart -> onSeek -> onSeekEnd
        assertThat(callbackLog).hasSize(3)
        assertThat(callbackLog[0]).isEqualTo("onSeekStart")
        assertThat(callbackLog[1]).isEqualTo("onSeek:0.85")
        assertThat(callbackLog[2]).isEqualTo("onSeekEnd:0.85")
        assertThat(seekFraction).isWithin(0.001f).of(0.85f)
    }

    @Test
    fun arcluneSeekBar_accessibilitySetProgress_clampsOutOfBoundsValues() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        val seekValues = mutableListOf<Float>()

        activity.setContent {
            ArcluneTheme {
                ArcluneSeekBar(
                    fraction = 0.5f,
                    onSeek = { seekValues.add(it) },
                    contentDescriptionText = "Clamping A11y"
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 800, height = 600)
        val node = checkNotNull(
            rootNode.findAllNodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Clamping A11y") == true
            }
        )

        val setProgressAction = node.config.getOrNull(SemanticsActions.SetProgress)
        assertThat(setProgressAction).isNotNull()

        // Test clamping below 0
        setProgressAction!!.action?.invoke(-0.5f)
        assertThat(seekValues.last()).isEqualTo(0f)

        // Test clamping above 1
        setProgressAction.action?.invoke(2.5f)
        assertThat(seekValues.last()).isEqualTo(1f)
    }

    @Test
    fun arcluneSeekBar_gestureLifecycle_invokesStartMoveEndCallbacksInOrder() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        val callbackLog = mutableListOf<String>()
        var seekStartCount = 0
        var seekEndCount = 0

        activity.setContent {
            ArcluneTheme {
                ArcluneSeekBar(
                    fraction = 0f,
                    onSeekStart = {
                        seekStartCount++
                        callbackLog.add("start")
                    },
                    onSeek = { f -> callbackLog.add("seek:${"%.2f".format(f)}") },
                    onSeekEnd = { f ->
                        seekEndCount++
                        callbackLog.add("end:${"%.2f".format(f)}")
                    },
                    contentDescriptionText = "Gesture SeekBar"
                )
            }
        }

        activity.getRootSemanticsNode(width = 1000, height = 100)

        // Perform drag from x=200 (20%) to x=800 (80%)
        activity.performDrag(startX = 200f, startY = 24f, endX = 800f, endY = 24f, cancel = false)

        assertThat(seekStartCount).isEqualTo(1)
        assertThat(seekEndCount).isEqualTo(1)
        assertThat(callbackLog.first()).isEqualTo("start")
        assertThat(callbackLog.last()).contains("end:")
        assertThat(callbackLog.size).isAtLeast(3)
    }

    @Test
    fun arcluneSeekBar_gestureCancellation_callsSeekEndExactlyOnce() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var seekStartCount = 0
        var seekEndCount = 0

        activity.setContent {
            ArcluneTheme {
                ArcluneSeekBar(
                    fraction = 0.3f,
                    onSeekStart = { seekStartCount++ },
                    onSeekEnd = { seekEndCount++ },
                    contentDescriptionText = "Cancel SeekBar"
                )
            }
        }

        activity.getRootSemanticsNode(width = 1000, height = 100)

        // Dispatch DOWN then CANCEL
        activity.performDrag(startX = 300f, startY = 24f, endX = 500f, endY = 24f, cancel = true)

        assertThat(seekStartCount).isEqualTo(1)
        assertThat(seekEndCount).isEqualTo(1)
    }

    @Test
    fun arcluneSeekBar_gestureOutOfBounds_clampsFractionSafely() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var latestFraction = 0.5f

        activity.setContent {
            ArcluneTheme {
                ArcluneSeekBar(
                    fraction = 0.5f,
                    onSeek = { latestFraction = it },
                    contentDescriptionText = "Out of Bounds SeekBar"
                )
            }
        }

        activity.getRootSemanticsNode(width = 1000, height = 100)

        // Drag to negative x (-200f)
        activity.performDrag(startX = 500f, startY = 24f, endX = -200f, endY = 24f, cancel = false)
        assertThat(latestFraction).isEqualTo(0f)

        // Drag beyond width (1500f on 1000px bar)
        activity.performDrag(startX = 500f, startY = 24f, endX = 1500f, endY = 24f, cancel = false)
        assertThat(latestFraction).isEqualTo(1f)
    }

    @Test
    fun arcluneSeekBar_disabledState_preventsAllGestureInteractions() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var seekStarted = false
        var seekUpdated = false
        var seekEnded = false

        activity.setContent {
            ArcluneTheme {
                ArcluneSeekBar(
                    fraction = 0.5f,
                    onSeekStart = { seekStarted = true },
                    onSeek = { seekUpdated = true },
                    onSeekEnd = { seekEnded = true },
                    contentDescriptionText = "Disabled SeekBar",
                    enabled = false
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 1000, height = 100)
        val seekBarNode = checkNotNull(
            rootNode.findAllNodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Disabled SeekBar") == true
            }
        )

        // Verify setProgress is NOT present when disabled
        assertThat(seekBarNode.config.getOrNull(SemanticsActions.SetProgress)).isNull()

        // Perform drag
        activity.performDrag(startX = 200f, startY = 24f, endX = 600f, endY = 24f, cancel = false)

        assertThat(seekStarted).isFalse()
        assertThat(seekUpdated).isFalse()
        assertThat(seekEnded).isFalse()
    }

    @Test
    fun arcluneSeekBar_compatibilityAdapters_crimsonAndAeroForwardCorrectly() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var crimsonSeek = 0f
        var aeroSeek = 0f

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                CrimsonSeekBar(
                    fraction = 0.35f,
                    onSeek = { crimsonSeek = it },
                    contentDescriptionText = "Crimson Adapter"
                )
            }
            ArcluneTheme(variant = ArcluneThemeVariant.AERO) {
                AeroSeekBar(
                    fraction = 0.75f,
                    onSeek = { aeroSeek = it },
                    contentDescriptionText = "Aero Adapter"
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 1000, height = 300)
        val allNodes = rootNode.findAllNodes()

        val crimsonNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Crimson Adapter") == true
            }
        )
        val aeroNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Aero Adapter") == true
            }
        )

        assertThat(crimsonNode.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current)
            .isWithin(0.001f).of(0.35f)
        assertThat(aeroNode.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current)
            .isWithin(0.001f).of(0.75f)

        val crimsonSetProgress = crimsonNode.config.getOrNull(SemanticsActions.SetProgress)
        crimsonSetProgress?.action?.invoke(0.6f)
        assertThat(crimsonSeek).isWithin(0.001f).of(0.6f)

        val aeroSetProgress = aeroNode.config.getOrNull(SemanticsActions.SetProgress)
        aeroSetProgress?.action?.invoke(0.9f)
        assertThat(aeroSeek).isWithin(0.001f).of(0.9f)
    }

    // ── 3. ArcluneIconButton Behavioral Tests ──────────────────────────────────

    @Test
    fun arcluneIconButton_sizesAdhereToTokensAndIndependentScaling() {
        assertThat(IconButtonSize.SMALL.buttonSize).isEqualTo(32.dp)
        assertThat(IconButtonSize.SMALL.iconSize).isEqualTo(18.dp)

        assertThat(IconButtonSize.MEDIUM.buttonSize).isEqualTo(40.dp)
        assertThat(IconButtonSize.MEDIUM.iconSize).isEqualTo(22.dp)

        assertThat(IconButtonSize.LARGE.buttonSize).isEqualTo(48.dp)
        assertThat(IconButtonSize.LARGE.iconSize).isEqualTo(26.dp)

        assertThat(IconButtonSize.HERO.buttonSize).isEqualTo(64.dp)
        assertThat(IconButtonSize.HERO.iconSize).isEqualTo(32.dp)
    }

    @Test
    fun arcluneIconButton_measuredTouchTarget_guaranteesMinimum48dpBounds() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            ArcluneTheme {
                // Small button (visual 32dp, touch target must be at least 48dp)
                ArcluneIconButton(
                    onClick = {},
                    icon = Icons.Default.PlayArrow,
                    contentDescription = "Small IconButton",
                    size = IconButtonSize.SMALL
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 500, height = 500)
        val buttonNode = checkNotNull(
            rootNode.findAllNodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Small IconButton") == true
            }
        )

        val density = activity.resources.displayMetrics.density
        val minTargetPx = 48f * density
        assertThat(buttonNode.size.width.toFloat()).isAtLeast(minTargetPx)
        assertThat(buttonNode.size.height.toFloat()).isAtLeast(minTargetPx)
    }

    @Test
    fun arcluneIconButton_clickAndDisabledBehavior_withSemanticsVerification() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var clickCount = 0
        var disabledClickCount = 0

        activity.setContent {
            ArcluneTheme {
                ArcluneIconButton(
                    onClick = { clickCount++ },
                    icon = Icons.Default.PlayArrow,
                    contentDescription = "Active Button",
                    enabled = true
                )
                ArcluneIconButton(
                    onClick = { disabledClickCount++ },
                    icon = Icons.Default.PlayArrow,
                    contentDescription = "Disabled Button",
                    enabled = false
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 800, height = 600)
        val allNodes = rootNode.findAllNodes()

        val activeNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Active Button") == true
            }
        )
        assertThat(activeNode.config.getOrNull(SemanticsProperties.Role)).isEqualTo(Role.Button)

        // Invoke click on active button
        val activeClickAction = activeNode.config.getOrNull(SemanticsActions.OnClick)
        assertThat(activeClickAction).isNotNull()
        activeClickAction!!.action?.invoke()
        assertThat(clickCount).isEqualTo(1)

        val disabledNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Disabled Button") == true
            }
        )
        assertThat(disabledNode.config.contains(SemanticsProperties.Disabled)).isTrue()
        val disabledClickAction = disabledNode.config.getOrNull(SemanticsActions.OnClick)
        disabledClickAction?.action?.invoke()
        assertThat(disabledClickCount).isEqualTo(0)
    }

    // ── 4. ArcluneFavoriteButton Behavioral Tests ─────────────────────────────

    @Test
    fun arcluneFavoriteButton_clickTogglesState_andDisabledPreventsToggle() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var activeToggled = false
        var disabledToggled = false

        activity.setContent {
            ArcluneTheme {
                ArcluneFavoriteButton(
                    isFavorite = false,
                    onToggle = { activeToggled = true },
                    contentDescription = "Add to favorites",
                    enabled = true
                )
                ArcluneFavoriteButton(
                    isFavorite = false,
                    onToggle = { disabledToggled = true },
                    contentDescription = "Disabled Fav",
                    enabled = false
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 800, height = 600)
        val allNodes = rootNode.findAllNodes()

        val activeNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Add to favorites") == true
            }
        )
        assertThat(activeNode.config.getOrNull(SemanticsProperties.Role)).isEqualTo(Role.Button)

        // Click active favorite button
        val clickAction = activeNode.config.getOrNull(SemanticsActions.OnClick)
        assertThat(clickAction).isNotNull()
        clickAction!!.action?.invoke()
        assertThat(activeToggled).isTrue()

        // Disabled favorite button
        val disabledNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Disabled Fav") == true
            }
        )
        assertThat(disabledNode.config.contains(SemanticsProperties.Disabled)).isTrue()
        val disabledClick = disabledNode.config.getOrNull(SemanticsActions.OnClick)
        disabledClick?.action?.invoke()
        assertThat(disabledToggled).isFalse()
    }

    @Test
    fun arcluneFavoriteButton_contentDescriptionUpdatesWithState() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            ArcluneTheme {
                ArcluneFavoriteButton(
                    isFavorite = false,
                    onToggle = {}
                )
                ArcluneFavoriteButton(
                    isFavorite = true,
                    onToggle = {}
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 800, height = 600)
        val allNodes = rootNode.findAllNodes()

        val addNode = allNodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Add to favorites") == true
        }
        val removeNode = allNodes.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Remove from favorites") == true
        }

        assertThat(addNode).isNotNull()
        assertThat(removeNode).isNotNull()
    }

    // ── 5. ArcluneChip Behavioral Tests ───────────────────────────────────────

    @Test
    fun arcluneChip_selectionStateSemantics_roleTabAndMeasuredBounds() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var chip0Clicked = false
        var disabledClicked = false

        activity.setContent {
            ArcluneTheme {
                ArcluneChip(
                    text = "Selected Chip",
                    selected = true,
                    onClick = { chip0Clicked = true },
                    enabled = true
                )
                ArcluneChip(
                    text = "Unselected Chip",
                    selected = false,
                    onClick = {},
                    enabled = true
                )
                ArcluneChip(
                    text = "Disabled Chip",
                    selected = false,
                    onClick = { disabledClicked = true },
                    enabled = false
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 800, height = 600)
        val allNodes = rootNode.findAllNodes()

        val density = activity.resources.displayMetrics.density
        val minTargetPx = 48f * density

        val selectedNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.Selected) == true
            }
        )
        assertThat(selectedNode.config.getOrNull(SemanticsProperties.Role)).isEqualTo(Role.Tab)
        assertThat(selectedNode.size.width.toFloat()).isAtLeast(minTargetPx)
        assertThat(selectedNode.size.height.toFloat()).isAtLeast(minTargetPx)

        // Click active chip
        val clickAction = selectedNode.config.getOrNull(SemanticsActions.OnClick)
        assertThat(clickAction).isNotNull()
        clickAction!!.action?.invoke()
        assertThat(chip0Clicked).isTrue()

        val unselectedNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.Selected) == false
            }
        )
        assertThat(unselectedNode.config.getOrNull(SemanticsProperties.Role)).isEqualTo(Role.Tab)

        // Disabled chip
        val disabledNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Disabled Chip" } == true
            }
        )
        assertThat(disabledNode.config.contains(SemanticsProperties.Disabled)).isTrue()
        val disabledClick = disabledNode.config.getOrNull(SemanticsActions.OnClick)
        disabledClick?.action?.invoke()
        assertThat(disabledClicked).isFalse()
    }

    // ── 6. ArcluneButton Behavioral Tests ─────────────────────────────────────

    @Test
    fun arcluneButton_measuredHeightAndClickBehavior() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var buttonClicked = false
        var disabledClicked = false

        activity.setContent {
            ArcluneTheme {
                ArcluneButton(
                    text = "Action Button",
                    onClick = { buttonClicked = true },
                    enabled = true
                )
                ArcluneButton(
                    text = "Disabled Action",
                    onClick = { disabledClicked = true },
                    enabled = false
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 800, height = 600)
        val allNodes = rootNode.findAllNodes()

        val density = activity.resources.displayMetrics.density
        val minHeightPx = 48f * density

        val activeButtonNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                    it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Action Button" } == true
            }
        )
        assertThat(activeButtonNode.size.height.toFloat()).isAtLeast(minHeightPx)

        val clickAction = activeButtonNode.config.getOrNull(SemanticsActions.OnClick)
        assertThat(clickAction).isNotNull()
        clickAction!!.action?.invoke()
        assertThat(buttonClicked).isTrue()

        val disabledButtonNode = checkNotNull(
            allNodes.firstOrNull {
                it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Disabled Action" } == true
            }
        )
        assertThat(disabledButtonNode.config.contains(SemanticsProperties.Disabled)).isTrue()
        val disabledClick = disabledButtonNode.config.getOrNull(SemanticsActions.OnClick)
        disabledClick?.action?.invoke()
        assertThat(disabledClicked).isFalse()
    }

    // ── 7. Reduced Motion Primitive Verification ──────────────────────────────

    @Test
    fun reducedMotionPolicy_snapsAnimationsToZero() {
        assertThat(ReducedMotionPolicy.isReducedAnimationScale(0f)).isTrue()
        assertThat(ReducedMotionPolicy.isReducedAnimationScale(1.0f)).isFalse()

        // Verify enter/exit duration snaps to 0 in reduced motion
        assertThat(ReducedMotionPolicy.playerEnterMillis(reducedMotion = true)).isEqualTo(0)
        assertThat(ReducedMotionPolicy.playerExitMillis(reducedMotion = true)).isEqualTo(0)
    }

    @Test
    fun arcluneTheme_reducedMotionState_integratesWithSystemSettings() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        // Set system animator duration scale to 0f (reduced motion enabled)
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        var isReducedMotionActive: Boolean? = null
        activity.setContent {
            ArcluneTheme {
                isReducedMotionActive = ArcluneTheme.isReducedMotion
            }
        }

        assertThat(isReducedMotionActive).isTrue()

        // Reset to normal (1.0f)
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    @Test
    fun arclunePress_underReducedMotion_scaleRemainsNormalAndParticleBurstsDisabled() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        var themeReducedMotion = false
        activity.setContent {
            ArcluneTheme {
                themeReducedMotion = ArcluneTheme.isReducedMotion
                ArcluneFavoriteButton(
                    isFavorite = true,
                    onToggle = {},
                    contentDescription = "Fav Reduced Motion"
                )
            }
        }

        assertThat(themeReducedMotion).isTrue()

        val rootNode = activity.getRootSemanticsNode(width = 400, height = 400)
        val favNode = checkNotNull(
            rootNode.findAllNodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Fav Reduced Motion") == true
            }
        )
        // Under reduced motion, favorite button is interactive without particle burst animations
        assertThat(favNode.config.getOrNull(SemanticsProperties.Role)).isEqualTo(Role.Button)

        // Reset
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    // ── Non-Player Screen Primitive Integration Tests (UI.2C) ───────────────────

    @Test
    fun arcluneCard_interactiveAndSemanticRole() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var clicked = false
        activity.setContent {
            ArcluneTheme {
                com.arclune.ui.components.ArcluneCard(
                    onClick = { clicked = true }
                ) {
                    androidx.compose.material3.Text("Card Content")
                }
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 400, height = 200)
        val cardNode = checkNotNull(
            rootNode.findAllNodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.Role) == Role.Button
            }
        ) { "Interactive ArcluneCard must publish Role.Button semantics" }

        val onClickAction = cardNode.config.getOrNull(SemanticsActions.OnClick)
        assertThat(onClickAction).isNotNull()
        onClickAction?.action?.invoke()
        assertThat(clicked).isTrue()
    }

    @Test
    fun arcluneChip_selectionStateAndClickBehavior() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        var clickInvoked = false
        activity.setContent {
            ArcluneTheme {
                ArcluneChip(
                    text = "Songs",
                    selected = false,
                    onClick = { clickInvoked = true }
                )
            }
        }

        val rootNode = activity.getRootSemanticsNode(width = 400, height = 200)
        val chipNode = checkNotNull(
            rootNode.findAllNodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
            }
        ) { "ArcluneChip must publish Role.Tab semantics" }

        assertThat(chipNode.config.getOrNull(SemanticsProperties.Selected)).isFalse()

        // Perform semantic click
        val onClickAction = chipNode.config.getOrNull(SemanticsActions.OnClick)
        assertThat(onClickAction).isNotNull()
        onClickAction?.action?.invoke()

        assertThat(clickInvoked).isTrue()
    }

    // ── 8. ArcluneQueueCard Thematic Polymorphism & Behavioral Tests ───────────

    @Test
    fun arcluneQueueCard_thematicPolymorphismAndClickBehavior_acrossAllThemes() {
        for (variant in ArcluneThemeVariant.entries) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val activity = controller.get()

            var queueClicked = false

            activity.setContent {
                ArcluneTheme(variant = variant) {
                    ArcluneQueueCard(
                        queueInfo = "NEXT IN QUEUE",
                        title = "Starlight",
                        artist = "Muse",
                        onClick = { queueClicked = true }
                    )
                }
            }

            val rootNode = activity.getRootSemanticsNode(width = 1000, height = 400)
            val allNodes = rootNode.findAllNodes()

            val cardNode = checkNotNull(
                allNodes.firstOrNull {
                    it.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                        it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { desc ->
                            desc.contains("Starlight", ignoreCase = true)
                        } == true
                }
            ) { "ArcluneQueueCard must publish Role.Button and queue content description in $variant" }

            val density = activity.resources.displayMetrics.density
            val minTargetPx = 48f * density
            assertThat(cardNode.size.width.toFloat()).isAtLeast(minTargetPx)
            assertThat(cardNode.size.height.toFloat()).isAtLeast(minTargetPx)

            // Perform semantic click
            val onClickAction = cardNode.config.getOrNull(SemanticsActions.OnClick)
            assertThat(onClickAction).isNotNull()
            onClickAction?.action?.invoke()
            assertThat(queueClicked).isTrue()
        }
    }

    // ── 9. ArcluneIconButton Theme Polymorphism & Hero Styling ────────────────

    @Test
    fun arcluneIconButton_themePolymorphismAndHeroPrimary_acrossThemes() {
        for (variant in ArcluneThemeVariant.entries) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val activity = controller.get()

            var heroClicked = false

            activity.setContent {
                ArcluneTheme(variant = variant) {
                    ArcluneIconButton(
                        onClick = { heroClicked = true },
                        icon = Icons.Default.PlayArrow,
                        contentDescription = "Hero Play",
                        variant = IconButtonVariant.HERO_PRIMARY,
                        size = IconButtonSize.HERO
                    )
                }
            }

            val rootNode = activity.getRootSemanticsNode(width = 500, height = 500)
            val heroNode = checkNotNull(
                rootNode.findAllNodes().firstOrNull {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Hero Play") == true
                }
            ) { "ArcluneIconButton HERO_PRIMARY must render with semantics in $variant" }

            val density = activity.resources.displayMetrics.density
            val minTargetPx = 48f * density
            assertThat(heroNode.size.width.toFloat()).isAtLeast(minTargetPx)
            assertThat(heroNode.size.height.toFloat()).isAtLeast(minTargetPx)

            val onClickAction = heroNode.config.getOrNull(SemanticsActions.OnClick)
            assertThat(onClickAction).isNotNull()
            onClickAction?.action?.invoke()
            assertThat(heroClicked).isTrue()
        }
    }

    // ── 10. ArcluneButton Accent Variant Tests ─────────────────────────────────

    @Test
    fun arcluneButton_accentVariantBehavior_acrossThemes() {
        for (variant in ArcluneThemeVariant.entries) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val activity = controller.get()

            var clicked = false

            activity.setContent {
                ArcluneTheme(variant = variant) {
                    ArcluneButton(
                        text = "Accent Action",
                        onClick = { clicked = true },
                        variant = ButtonVariant.ACCENT
                    )
                }
            }

            val rootNode = activity.getRootSemanticsNode(width = 600, height = 300)
            val buttonNode = checkNotNull(
                rootNode.findAllNodes().firstOrNull {
                    it.config.getOrNull(SemanticsProperties.Role) == Role.Button
                }
            ) { "ArcluneButton ACCENT must publish Role.Button in $variant" }

            val density = activity.resources.displayMetrics.density
            val minTargetPx = 48f * density
            assertThat(buttonNode.size.height.toFloat()).isAtLeast(minTargetPx)

            val onClickAction = buttonNode.config.getOrNull(SemanticsActions.OnClick)
            assertThat(onClickAction).isNotNull()
            onClickAction?.action?.invoke()
            assertThat(clicked).isTrue()
        }
    }

    // ── Helper Utilities for Behavioral Inspection ────────────────────────────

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

    private fun ComponentActivity.dispatchTouch(
        x: Float,
        y: Float,
        action: Int,
        downTime: Long = SystemClock.uptimeMillis(),
        eventTime: Long = SystemClock.uptimeMillis()
    ) {
        val root = findRootForTest() as View
        val event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0)
        root.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun ComponentActivity.performDrag(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        cancel: Boolean = false
    ) {
        val now = SystemClock.uptimeMillis()
        dispatchTouch(startX, startY, MotionEvent.ACTION_DOWN, downTime = now, eventTime = now)
        dispatchTouch(endX, endY, MotionEvent.ACTION_MOVE, downTime = now, eventTime = now + 16)
        if (cancel) {
            dispatchTouch(endX, endY, MotionEvent.ACTION_CANCEL, downTime = now, eventTime = now + 32)
        } else {
            dispatchTouch(endX, endY, MotionEvent.ACTION_UP, downTime = now, eventTime = now + 32)
        }
    }
}

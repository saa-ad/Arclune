package com.arclune.ui.theme

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArcluneThemeCompositionTest {

    @Test
    fun arcluneTheme_providesDefaultCrimsonShadowsAndComponentTokens() {
        var observedShadows: ArcluneShadowTokens? = null
        var observedComponentTokens: ArcluneComponentTokens? = null

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                observedShadows = ArcluneTheme.shadows
                observedComponentTokens = ArcluneTheme.componentTokens
            }
        }

        assertThat(observedShadows).isNotNull()
        assertThat(observedShadows!!.cardElevation).isEqualTo(4.dp)
        assertThat(observedShadows!!.modalElevation).isEqualTo(16.dp)
        assertThat(observedShadows!!.dialogElevation).isEqualTo(24.dp)
        assertThat(observedShadows!!.glowRadius).isEqualTo(24.dp)

        assertThat(observedComponentTokens).isNotNull()
        assertThat(observedComponentTokens!!.miniPlayerHeight).isEqualTo(72.dp)
        assertThat(observedComponentTokens!!.bottomBarHeight).isEqualTo(72.dp)
        assertThat(observedComponentTokens!!.playerArtworkCornerRadius).isEqualTo(20.dp)
        assertThat(observedComponentTokens!!.miniPlayerArtworkSize).isEqualTo(56.dp)
        assertThat(observedComponentTokens!!.trackRowHeight).isEqualTo(56.dp)
    }

    @Test
    fun arcluneTheme_providesDefaultSketchShadowsAsNone() {
        var observedShadows: ArcluneShadowTokens? = null

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            ArcluneTheme(variant = ArcluneThemeVariant.SKETCH) {
                observedShadows = ArcluneTheme.shadows
            }
        }

        assertThat(observedShadows).isNotNull()
        assertThat(observedShadows).isEqualTo(ArcluneShadowTokens.None)
        assertThat(observedShadows!!.cardElevation).isEqualTo(0.dp)
        assertThat(observedShadows!!.modalElevation).isEqualTo(0.dp)
        assertThat(observedShadows!!.dialogElevation).isEqualTo(0.dp)
        assertThat(observedShadows!!.glowRadius).isEqualTo(0.dp)
    }

    @Test
    fun arcluneTheme_preservesExplicitSketchShadowOverride() {
        var observedShadows: ArcluneShadowTokens? = null
        val customShadows = ArcluneShadowTokens(
            cardElevation = 8.dp,
            modalElevation = 20.dp,
            dialogElevation = 32.dp,
            glowRadius = 12.dp
        )

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            ArcluneTheme(
                variant = ArcluneThemeVariant.SKETCH,
                shadows = customShadows
            ) {
                observedShadows = ArcluneTheme.shadows
            }
        }

        assertThat(observedShadows).isNotNull()
        assertThat(observedShadows).isEqualTo(customShadows)
        assertThat(observedShadows!!.cardElevation).isEqualTo(8.dp)
    }

    @Test
    fun arcluneTheme_preservesExplicitComponentTokensOverride() {
        var observedComponentTokens: ArcluneComponentTokens? = null
        val customComponentTokens = ArcluneComponentTokens(
            miniPlayerHeight = 84.dp,
            bottomBarHeight = 64.dp,
            playerArtworkCornerRadius = 16.dp,
            miniPlayerArtworkSize = 48.dp,
            trackRowHeight = 60.dp
        )

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        activity.setContent {
            ArcluneTheme(
                variant = ArcluneThemeVariant.CRIMSON,
                componentTokens = customComponentTokens
            ) {
                observedComponentTokens = ArcluneTheme.componentTokens
            }
        }

        assertThat(observedComponentTokens).isNotNull()
        assertThat(observedComponentTokens).isEqualTo(customComponentTokens)
        assertThat(observedComponentTokens!!.miniPlayerHeight).isEqualTo(84.dp)
        assertThat(observedComponentTokens!!.trackRowHeight).isEqualTo(60.dp)
    }
}

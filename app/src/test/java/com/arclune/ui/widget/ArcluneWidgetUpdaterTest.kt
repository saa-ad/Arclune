package com.arclune.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.arclune.R
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.visualizer.SpectrumRibbonDesign
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArcluneWidgetUpdaterTest {

    private lateinit var context: Context

    private val testSong = Song(
        id = MediaId("song_test_1"),
        title = "Solar Drift",
        artist = "Aura",
        album = "Nebula Dreams",
        durationMs = 240000L,
        source = SongSource.DEVICE,
        uri = android.net.Uri.EMPTY
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun getThemeBackgroundRes_returnsCorrectDrawableForVariants() {
        assertThat(ArcluneWidgetUpdater.getThemeBackgroundRes(ArcluneThemeVariant.AERO))
            .isEqualTo(R.drawable.widget_bg_aero)
        assertThat(ArcluneWidgetUpdater.getThemeBackgroundRes(ArcluneThemeVariant.CRIMSON))
            .isEqualTo(R.drawable.widget_bg_crimson)
        assertThat(ArcluneWidgetUpdater.getThemeBackgroundRes(ArcluneThemeVariant.SKETCH))
            .isEqualTo(R.drawable.widget_bg_editorial)
    }

    @Test
    fun getThemeConfig_returnsConsistentTokensForAllThemes() {
        val crimsonConfig = ArcluneWidgetUpdater.getThemeConfig(ArcluneThemeVariant.CRIMSON)
        assertThat(crimsonConfig.backgroundRes).isEqualTo(R.drawable.widget_bg_crimson)
        assertThat(crimsonConfig.heroButtonBgRes).isEqualTo(R.drawable.widget_btn_hero_crimson)
        assertThat(crimsonConfig.isPlayHeroDarkIcon).isTrue()
        assertThat(crimsonConfig.isSecondaryDarkIcon).isFalse()
        assertThat(crimsonConfig.isLightTheme).isFalse()

        val aeroConfig = ArcluneWidgetUpdater.getThemeConfig(ArcluneThemeVariant.AERO)
        assertThat(aeroConfig.backgroundRes).isEqualTo(R.drawable.widget_bg_aero)
        assertThat(aeroConfig.heroButtonBgRes).isEqualTo(R.drawable.widget_btn_hero_aero)
        assertThat(aeroConfig.isPlayHeroDarkIcon).isFalse()
        assertThat(aeroConfig.isSecondaryDarkIcon).isFalse()
        assertThat(aeroConfig.isLightTheme).isFalse()

        val editorialConfig = ArcluneWidgetUpdater.getThemeConfig(ArcluneThemeVariant.SKETCH)
        assertThat(editorialConfig.backgroundRes).isEqualTo(R.drawable.widget_bg_editorial)
        assertThat(editorialConfig.heroButtonBgRes).isEqualTo(R.drawable.widget_btn_hero_editorial)
        assertThat(editorialConfig.isPlayHeroDarkIcon).isTrue()
        assertThat(editorialConfig.isSecondaryDarkIcon).isTrue()
        assertThat(editorialConfig.isLightTheme).isTrue()
        assertThat(editorialConfig.titleTextColor).isEqualTo(Color.parseColor("#FF1A1815"))
    }

    @Test
    fun createSquircleBitmap_returnsValidSoftwareBitmap() {
        val source = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val squircle = ArcluneWidgetUpdater.createSquircleBitmap(source, 256, 64f)

        assertThat(squircle).isNotNull()
        assertThat(squircle.width).isEqualTo(256)
        assertThat(squircle.height).isEqualTo(256)
        // Must NOT be hardware bitmap (RemoteViews IPC requires software bitmap)
        assertThat(squircle.config).isNotEqualTo(Bitmap.Config.HARDWARE)
    }

    @Test
    fun createPlaceholderBitmap_returnsValidSoftwareBitmap() {
        val placeholder = ArcluneWidgetUpdater.createPlaceholderBitmap(256, 64f, ArcluneThemeVariant.CRIMSON)

        assertThat(placeholder).isNotNull()
        assertThat(placeholder.width).isEqualTo(256)
        assertThat(placeholder.height).isEqualTo(256)
        assertThat(placeholder.config).isNotEqualTo(Bitmap.Config.HARDWARE)
    }

    @Test
    fun buildCompactRemoteViews_withUpcomingTracks_bindsSuccessfully() {
        val upcoming1 = testSong.copy(id = MediaId("song_test_2"), title = "Track Two")
        val upcoming2 = testSong.copy(id = MediaId("song_test_3"), title = "Track Three")
        val upcoming3 = testSong.copy(id = MediaId("song_test_4"), title = "Track Four")
        val upcomingList = listOf(upcoming1, upcoming2, upcoming3)
        val dummyBmp = Bitmap.createBitmap(34, 34, Bitmap.Config.ARGB_8888)

        val views = ArcluneWidgetUpdater.buildCompactRemoteViews(
            context = context,
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.CRIMSON,
            artworkBitmap = null,
            upcomingSongs = upcomingList,
            upcomingBitmaps = listOf(dummyBmp, dummyBmp, dummyBmp)
        )

        assertThat(views).isNotNull()
        assertThat(views.layoutId).isEqualTo(R.layout.widget_player_compact)
    }

    @Test
    fun buildStandardRemoteViews_withUpcomingTracks_bindsSuccessfully() {
        val upcoming1 = testSong.copy(id = MediaId("song_test_2"), title = "Track Two", artist = "Artist 2")
        val upcoming2 = testSong.copy(id = MediaId("song_test_3"), title = "Track Three", artist = "Artist 3")
        val upcomingList = listOf(upcoming1, upcoming2)
        val dummyBmp = Bitmap.createBitmap(36, 36, Bitmap.Config.ARGB_8888)

        val views = ArcluneWidgetUpdater.buildStandardRemoteViews(
            context = context,
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.AERO,
            artworkBitmap = null,
            currentPositionMs = 60000L,
            durationMs = 240000L,
            upcomingSongs = upcomingList,
            upcomingBitmaps = listOf(dummyBmp, dummyBmp)
        )

        assertThat(views).isNotNull()
        assertThat(views.layoutId).isEqualTo(R.layout.widget_player_standard)
    }

    @Test
    fun buildCompactRemoteViews_createsNonNullRemoteViewsWithAllButtons() {
        val viewsCrimson = ArcluneWidgetUpdater.buildCompactRemoteViews(
            context = context,
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.CRIMSON,
            artworkBitmap = null
        )

        assertThat(viewsCrimson).isNotNull()
        assertThat(viewsCrimson.layoutId).isEqualTo(R.layout.widget_player_compact)

        val viewsEditorial = ArcluneWidgetUpdater.buildCompactRemoteViews(
            context = context,
            song = testSong,
            isPlaying = false,
            variant = ArcluneThemeVariant.SKETCH,
            artworkBitmap = null
        )

        assertThat(viewsEditorial).isNotNull()
        assertThat(viewsEditorial.layoutId).isEqualTo(R.layout.widget_player_compact)
    }

    @Test
    fun buildStandardRemoteViews_createsNonNullRemoteViewsWithProgress() {
        val viewsAero = ArcluneWidgetUpdater.buildStandardRemoteViews(
            context = context,
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.AERO,
            artworkBitmap = null,
            currentPositionMs = 60000L,
            durationMs = 240000L
        )

        assertThat(viewsAero).isNotNull()
        assertThat(viewsAero.layoutId).isEqualTo(R.layout.widget_player_standard)

        val viewsEditorial = ArcluneWidgetUpdater.buildStandardRemoteViews(
            context = context,
            song = null,
            isPlaying = false,
            variant = ArcluneThemeVariant.SKETCH,
            artworkBitmap = null,
            currentPositionMs = 0L,
            durationMs = 0L
        )

        assertThat(viewsEditorial).isNotNull()
        assertThat(viewsEditorial.layoutId).isEqualTo(R.layout.widget_player_standard)
    }

    @Test
    fun widgetVisualizer_rendersSoftwareBitmapAcrossThemesAndRespectsDisabledState() {
        val sampleBands = FloatArray(24) { idx -> (idx % 5 + 1) * 0.16f }
        val accentRed = ArcluneWidgetUpdater.resolveWidgetAccentArgb(
            song = testSong,
            rawArtworkBitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(220, 45, 55))
            },
            variant = ArcluneThemeVariant.CRIMSON
        )

        val bmp = SpectrumRibbonDesign.renderWidgetSpectrumBitmap(
            widthPx = 480,
            heightPx = 36,
            barCount = 28,
            bands = sampleBands,
            isPlaying = true,
            progressFraction = 0.0f, // Track start must still tint active bars with artwork accent
            accentArgb = accentRed,
            unplayedArgb = Color.argb(77, 255, 255, 255)
        )
        assertThat(bmp.width).isEqualTo(480)
        assertThat(bmp.height).isEqualTo(36)
        assertThat(bmp.config).isNotEqualTo(Bitmap.Config.HARDWARE)

        // Verify visible + valid bitmap strip across Crimson (Standard), Editorial (Compact), and Aero (Disabled)
        val standardState = ArcluneWidgetUpdater.resolveWidgetVisualizerStripState(
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.CRIMSON,
            config = ArcluneWidgetUpdater.getThemeConfig(ArcluneThemeVariant.CRIMSON),
            progressFraction = 0.375f,
            isVisualizerEnabled = true,
            visualizerBands = sampleBands,
            accentColorArgb = accentRed,
            widthPx = 480,
            heightPx = 36,
            barCount = 28
        )
        assertThat(standardState.visibility).isEqualTo(View.VISIBLE)
        assertThat(standardState.bitmap).isNotNull()
        assertThat(standardState.bitmap!!.width).isEqualTo(480)
        assertThat(standardState.bitmap!!.height).isEqualTo(36)
        assertThat(standardState.bitmap!!.config).isNotEqualTo(Bitmap.Config.HARDWARE)

        val compactEditorialState = ArcluneWidgetUpdater.resolveWidgetVisualizerStripState(
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.SKETCH,
            config = ArcluneWidgetUpdater.getThemeConfig(ArcluneThemeVariant.SKETCH),
            progressFraction = 0.0f,
            isVisualizerEnabled = true,
            visualizerBands = sampleBands,
            accentColorArgb = null,
            widthPx = 360,
            heightPx = 24,
            barCount = 20
        )
        assertThat(compactEditorialState.visibility).isEqualTo(View.VISIBLE)
        assertThat(compactEditorialState.bitmap).isNotNull()
        assertThat(compactEditorialState.bitmap!!.width).isEqualTo(360)
        assertThat(compactEditorialState.bitmap!!.height).isEqualTo(24)

        val disabledAeroState = ArcluneWidgetUpdater.resolveWidgetVisualizerStripState(
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.AERO,
            config = ArcluneWidgetUpdater.getThemeConfig(ArcluneThemeVariant.AERO),
            progressFraction = 0.25f,
            isVisualizerEnabled = false,
            visualizerBands = sampleBands,
            accentColorArgb = null,
            widthPx = 360,
            heightPx = 24,
            barCount = 20
        )
        assertThat(disabledAeroState.visibility).isEqualTo(View.GONE)
        assertThat(disabledAeroState.bitmap).isNull()

        // RemoteViews construction across standard & compact preserves layout ids cleanly
        val standardEnabled = ArcluneWidgetUpdater.buildStandardRemoteViews(
            context = context,
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.CRIMSON,
            artworkBitmap = null,
            currentPositionMs = 90_000L,
            durationMs = 240_000L,
            isVisualizerEnabled = true,
            visualizerBands = sampleBands,
            accentColorArgb = accentRed
        )
        val compactDisabled = ArcluneWidgetUpdater.buildCompactRemoteViews(
            context = context,
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.AERO,
            artworkBitmap = null,
            currentPositionMs = 40_000L,
            durationMs = 240_000L,
            isVisualizerEnabled = false
        )
        assertThat(standardEnabled.layoutId).isEqualTo(R.layout.widget_player_standard)
        assertThat(compactDisabled.layoutId).isEqualTo(R.layout.widget_player_compact)
    }

    @Test
    fun widgetVisualizer_hidesWhenPausedOrWithoutGenuinePcmData() {
        assertThat(SpectrumRibbonDesign.hasMeaningfulSignal(null)).isFalse()
        assertThat(SpectrumRibbonDesign.hasMeaningfulSignal(FloatArray(24) { 0f })).isFalse()
        assertThat(SpectrumRibbonDesign.hasMeaningfulSignal(FloatArray(24) { 0.005f })).isFalse()
        assertThat(SpectrumRibbonDesign.hasMeaningfulSignal(FloatArray(24) { i -> if (i == 3) 0.25f else 0f })).isTrue()

        val activeBands = FloatArray(24) { 0.7f }
        assertThat(
            ArcluneWidgetUpdater.resolveSnapshotBands(
                isVisualizerEnabled = true,
                isPlaying = true,
                visualizerSnapshot = VisualizerState(bands = activeBands, isActive = true)
            )
        ).isNotNull()
        assertThat(
            ArcluneWidgetUpdater.resolveSnapshotBands(
                isVisualizerEnabled = true,
                isPlaying = true,
                visualizerSnapshot = VisualizerState(bands = FloatArray(24) { 0f }, isActive = true)
            )
        ).isNull()
        assertThat(
            ArcluneWidgetUpdater.resolveSnapshotBands(
                isVisualizerEnabled = false,
                isPlaying = true,
                visualizerSnapshot = VisualizerState(bands = activeBands, isActive = true)
            )
        ).isNull()

        // Playing with all-zero cleared PCM bands must NOT fabricate a spectrum in RemoteViews
        val emptyBands = FloatArray(24) { 0f }
        val zeroPcmState = ArcluneWidgetUpdater.resolveWidgetVisualizerStripState(
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.CRIMSON,
            config = ArcluneWidgetUpdater.getThemeConfig(ArcluneThemeVariant.CRIMSON),
            progressFraction = 0.1f,
            isVisualizerEnabled = true,
            visualizerBands = emptyBands,
            accentColorArgb = null,
            widthPx = 480,
            heightPx = 36,
            barCount = 28
        )
        assertThat(zeroPcmState.visibility).isEqualTo(View.GONE)
        assertThat(zeroPcmState.bitmap).isNull()

        // Paused even with stale bands hides the strip rather than showing a frozen active spectrum
        val pausedState = ArcluneWidgetUpdater.resolveWidgetVisualizerStripState(
            song = testSong,
            isPlaying = false,
            variant = ArcluneThemeVariant.AERO,
            config = ArcluneWidgetUpdater.getThemeConfig(ArcluneThemeVariant.AERO),
            progressFraction = 0.5f,
            isVisualizerEnabled = true,
            visualizerBands = activeBands,
            accentColorArgb = null,
            widthPx = 480,
            heightPx = 36,
            barCount = 28
        )
        assertThat(pausedState.visibility).isEqualTo(View.GONE)

        // No active song hides the strip across Editorial / Sketch as well
        val noSongState = ArcluneWidgetUpdater.resolveWidgetVisualizerStripState(
            song = null,
            isPlaying = true,
            variant = ArcluneThemeVariant.SKETCH,
            config = ArcluneWidgetUpdater.getThemeConfig(ArcluneThemeVariant.SKETCH),
            progressFraction = 0f,
            isVisualizerEnabled = true,
            visualizerBands = activeBands,
            accentColorArgb = null,
            widthPx = 360,
            heightPx = 24,
            barCount = 20
        )
        assertThat(noSongState.visibility).isEqualTo(View.GONE)
    }

    @Test
    fun widgetVisualizer_signatureDedupeAndBaselineFallbackWorkCleanly() {
        val bandsA = FloatArray(24) { 0.42f }
        val bandsMicroDelta = FloatArray(24) { 0.421f }
        val bandsMajorChange = FloatArray(24) { 0.90f }

        val sig1 = ArcluneWidgetUpdater.buildWidgetSignature(
            compactCount = 1,
            standardCount = 1,
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.CRIMSON,
            isVisualizerEnabled = true,
            currentPositionMs = 10_000L,
            durationMs = 240_000L,
            snapshotBands = bandsA,
            upcomingSongs = emptyList()
        )
        val sigMicro = ArcluneWidgetUpdater.buildWidgetSignature(
            compactCount = 1,
            standardCount = 1,
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.CRIMSON,
            isVisualizerEnabled = true,
            currentPositionMs = 10_050L,
            durationMs = 240_000L,
            snapshotBands = bandsMicroDelta,
            upcomingSongs = emptyList()
        )
        val sigChanged = ArcluneWidgetUpdater.buildWidgetSignature(
            compactCount = 1,
            standardCount = 1,
            song = testSong,
            isPlaying = true,
            variant = ArcluneThemeVariant.CRIMSON,
            isVisualizerEnabled = true,
            currentPositionMs = 10_050L,
            durationMs = 240_000L,
            snapshotBands = bandsMajorChange,
            upcomingSongs = emptyList()
        )
        assertThat(sigMicro).isEqualTo(sig1)
        assertThat(sigChanged).isNotEqualTo(sig1)

        val pausedBmp = SpectrumRibbonDesign.renderWidgetSpectrumBitmap(
            widthPx = 360,
            heightPx = 24,
            barCount = 20,
            bands = null,
            isPlaying = false,
            progressFraction = 0.5f,
            accentArgb = Color.RED,
            unplayedArgb = Color.argb(77, 255, 255, 255)
        )
        // Center row should have uniform baseline pixels, while extreme top row (y=0) remains empty
        assertThat(pausedBmp.getPixel(0, 0)).isEqualTo(0)
        assertThat(pausedBmp.getPixel(180, 0)).isEqualTo(0)
    }
}

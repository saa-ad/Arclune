package com.arclune.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.LruCache
import android.view.View
import android.widget.RemoteViews
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.compose.ui.graphics.toArgb
import com.arclune.MainActivity
import com.arclune.R
import com.arclune.domain.model.Song
import com.arclune.domain.repository.SettingsRepository
import com.arclune.ui.components.ARTWORK_THUMBNAIL_SIZE_PX
import com.arclune.ui.player.PlayerExpansionHub
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.ArtworkPaletteExtractor
import com.arclune.ui.visualizer.SpectrumRibbonDesign
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ArcluneWidgetEntryPoint {
    fun playbackController(): com.arclune.playback.PlaybackController
    fun queueManager(): com.arclune.playback.queue.QueueManager
    fun settingsRepository(): SettingsRepository
    fun visualizerController(): com.arclune.domain.visualizer.VisualizerController
}

data class WidgetThemeConfig(
    val backgroundRes: Int,
    val heroButtonBgRes: Int,
    val isPlayHeroDarkIcon: Boolean,
    val isSecondaryDarkIcon: Boolean,
    val titleTextColor: Int,
    val artistTextColor: Int,
    val albumTextColor: Int,
    val isLightTheme: Boolean
)

/**
 * Manages atomic RemoteViews construction and state pushing for Arclune home-screen widgets.
 */
object ArcluneWidgetUpdater {

    const val ACTION_PLAY_PAUSE = "com.arclune.widget.ACTION_PLAY_PAUSE"
    const val ACTION_NEXT = "com.arclune.widget.ACTION_NEXT"
    const val ACTION_PREVIOUS = "com.arclune.widget.ACTION_PREVIOUS"
    const val ACTION_PLAY_UPCOMING = "com.arclune.widget.ACTION_PLAY_UPCOMING"
    const val EXTRA_SONG_ID = "com.arclune.widget.EXTRA_SONG_ID"
    const val EXTRA_SLOT_INDEX = "com.arclune.widget.EXTRA_SLOT_INDEX"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val updateGeneration = AtomicLong(0L)
    private val squircleCache = LruCache<String, Bitmap>(16)
    private val rawArtworkCache = LruCache<String, Bitmap>(12)
    @Volatile private var lastPublishedSignature: String? = null

    fun hasActiveWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        val compactIds = manager.getAppWidgetIds(
            ComponentName(context, ArcluneCompactWidgetProvider::class.java)
        )
        if (compactIds.isNotEmpty()) return true
        val standardIds = manager.getAppWidgetIds(
            ComponentName(context, ArcluneStandardWidgetProvider::class.java)
        )
        return standardIds.isNotEmpty()
    }

    internal fun resetCachesForTest() {
        squircleCache.evictAll()
        rawArtworkCache.evictAll()
        lastPublishedSignature = null
    }

    fun updateAllWidgets(
        context: Context,
        song: Song?,
        isPlaying: Boolean,
        currentPositionMs: Long = 0L,
        durationMs: Long = 0L,
        upcomingSongs: List<Song> = emptyList()
    ) {
        val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
        val compactIds = appWidgetManager.getAppWidgetIds(
            ComponentName(context, ArcluneCompactWidgetProvider::class.java)
        )
        val standardIds = appWidgetManager.getAppWidgetIds(
            ComponentName(context, ArcluneStandardWidgetProvider::class.java)
        )

        if (compactIds.isEmpty() && standardIds.isEmpty()) return

        val currentGen = updateGeneration.incrementAndGet()

        scope.launch {
            val entryPoint = try {
                EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    ArcluneWidgetEntryPoint::class.java
                )
            } catch (_: Exception) {
                null
            }

            val themeId = entryPoint?.settingsRepository()?.themeMode?.first()
                ?: ArcluneThemeVariant.CRIMSON.id
            val isVisualizerEnabled = runCatching {
                entryPoint?.settingsRepository()?.isVisualizerEnabled?.first() ?: true
            }.getOrDefault(true)
            val visualizerSnapshot = runCatching {
                entryPoint?.visualizerController()?.visualizerState?.value
            }.getOrNull()
            val variant = when (themeId.trim().lowercase()) {
                "aero" -> ArcluneThemeVariant.AERO
                "sketch", "editorial", "editorial_modern" -> ArcluneThemeVariant.SKETCH
                else -> ArcluneThemeVariant.CRIMSON
            }

            val resolvedUpcoming = if (upcomingSongs.isNotEmpty()) {
                upcomingSongs.take(3)
            } else {
                entryPoint?.queueManager()?.getUpcomingTracks(3) ?: emptyList()
            }

            val snapshotBands = resolveSnapshotBands(
                isVisualizerEnabled = isVisualizerEnabled,
                isPlaying = isPlaying,
                visualizerSnapshot = visualizerSnapshot
            )

            val signature = buildWidgetSignature(
                compactCount = compactIds.size,
                standardCount = standardIds.size,
                song = song,
                isPlaying = isPlaying,
                variant = variant,
                isVisualizerEnabled = isVisualizerEnabled,
                currentPositionMs = currentPositionMs,
                durationMs = durationMs,
                snapshotBands = snapshotBands,
                upcomingSongs = resolvedUpcoming
            )
            if (signature == lastPublishedSignature) {
                return@launch
            }

            val currentArtworkDeferred = async { loadArtworkBitmap(context, song?.artworkUri) }
            val upcomingArtworkDeferred = resolvedUpcoming.map { track ->
                async { loadArtworkBitmap(context, track.artworkUri) }
            }

            val rawBitmap = currentArtworkDeferred.await()
            val upcomingRawBitmaps = upcomingArtworkDeferred.awaitAll()

            if (currentGen != updateGeneration.get()) {
                // A newer update superseded this one while loading artwork
                return@launch
            }

            val artworkAccentArgb = resolveWidgetAccentArgb(song, rawBitmap, variant)

            val artworkBitmap = rawBitmap?.let {
                cachedSquircleBitmap(song?.artworkUri, it, 256, 64f, variant)
            } ?: createPlaceholderBitmap(256, 64f, variant)

            val upcomingBitmaps = upcomingRawBitmaps.mapIndexed { index, raw ->
                val track = resolvedUpcoming.getOrNull(index)
                raw?.let { cachedSquircleBitmap(track?.artworkUri, it, 160, 40f, variant) }
                    ?: createPlaceholderBitmap(160, 40f, variant)
            }

            lastPublishedSignature = signature

            if (compactIds.isNotEmpty()) {
                val compactViews = buildCompactRemoteViews(
                    context,
                    song,
                    isPlaying,
                    variant,
                    artworkBitmap,
                    resolvedUpcoming,
                    upcomingBitmaps,
                    currentPositionMs,
                    durationMs,
                    isVisualizerEnabled = isVisualizerEnabled,
                    visualizerBands = snapshotBands,
                    accentColorArgb = artworkAccentArgb
                )
                appWidgetManager.updateAppWidget(compactIds, compactViews)
            }

            if (standardIds.isNotEmpty()) {
                val standardViews = buildStandardRemoteViews(
                    context,
                    song,
                    isPlaying,
                    variant,
                    artworkBitmap,
                    currentPositionMs,
                    durationMs,
                    resolvedUpcoming,
                    upcomingBitmaps,
                    isVisualizerEnabled = isVisualizerEnabled,
                    visualizerBands = snapshotBands,
                    accentColorArgb = artworkAccentArgb
                )
                appWidgetManager.updateAppWidget(standardIds, standardViews)
            }
        }
    }

    private fun cachedSquircleBitmap(
        uri: Uri?,
        source: Bitmap,
        sizePx: Int,
        cornerRadiusPx: Float,
        variant: ArcluneThemeVariant
    ): Bitmap {
        val key = "${uri?.toString() ?: source.hashCode()}|${variant.name}|$sizePx|${cornerRadiusPx.toInt()}"
        squircleCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val created = createSquircleBitmap(source, sizePx, cornerRadiusPx)
        squircleCache.put(key, created)
        return created
    }

    private suspend fun loadArtworkBitmap(context: Context, artworkUri: Uri?): Bitmap? {
        if (artworkUri == null || artworkUri == Uri.EMPTY) return null
        val key = artworkUri.toString()
        rawArtworkCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        return withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(ARTWORK_THUMBNAIL_SIZE_PX, ARTWORK_THUMBNAIL_SIZE_PX)
                    .allowHardware(false)
                    .build()
                val result = Coil.imageLoader(context).execute(request)
                if (result is SuccessResult) {
                    (result.drawable as? BitmapDrawable)?.bitmap?.also { bmp ->
                        rawArtworkCache.put(key, bmp)
                    }
                } else null
            } catch (_: Exception) {
                null
            }
        }
    }

    fun getThemeBackgroundRes(variant: ArcluneThemeVariant): Int {
        return when (variant) {
            ArcluneThemeVariant.AERO -> R.drawable.widget_bg_aero
            ArcluneThemeVariant.CRIMSON -> R.drawable.widget_bg_crimson
            else -> R.drawable.widget_bg_editorial
        }
    }

    fun getThemeConfig(variant: ArcluneThemeVariant): WidgetThemeConfig {
        return when (variant) {
            ArcluneThemeVariant.AERO -> WidgetThemeConfig(
                backgroundRes = R.drawable.widget_bg_aero,
                heroButtonBgRes = R.drawable.widget_btn_hero_aero,
                isPlayHeroDarkIcon = false,
                isSecondaryDarkIcon = false,
                titleTextColor = Color.parseColor("#FFFFFFFF"),
                artistTextColor = Color.parseColor("#D0E6FF"),
                albumTextColor = Color.parseColor("#90C0E8"),
                isLightTheme = false
            )
            ArcluneThemeVariant.CRIMSON -> WidgetThemeConfig(
                backgroundRes = R.drawable.widget_bg_crimson,
                heroButtonBgRes = R.drawable.widget_btn_hero_crimson,
                isPlayHeroDarkIcon = true,
                isSecondaryDarkIcon = false,
                titleTextColor = Color.parseColor("#FFFFFFFF"),
                artistTextColor = Color.parseColor("#B3FFFFFF"),
                albumTextColor = Color.parseColor("#80FFFFFF"),
                isLightTheme = false
            )
            else -> WidgetThemeConfig(
                backgroundRes = R.drawable.widget_bg_editorial,
                heroButtonBgRes = R.drawable.widget_btn_hero_editorial,
                isPlayHeroDarkIcon = true,
                isSecondaryDarkIcon = true,
                titleTextColor = Color.parseColor("#FF1A1815"),
                artistTextColor = Color.parseColor("#FF5A5550"),
                albumTextColor = Color.parseColor("#805A5550"),
                isLightTheme = true
            )
        }
    }

    fun createSquircleBitmap(source: Bitmap, sizePx: Int, cornerRadiusPx: Float): Bitmap {
        val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = maxOf(sizePx.toFloat() / source.width, sizePx.toFloat() / source.height)
        val dx = (sizePx - source.width * scale) / 2f
        val dy = (sizePx - source.height * scale) / 2f
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(dx, dy)
        }
        shader.setLocalMatrix(matrix)
        paint.shader = shader

        val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, paint)
        return output
    }

    fun createPlaceholderBitmap(sizePx: Int, cornerRadiusPx: Float, variant: ArcluneThemeVariant): Bitmap {
        val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val (bgColor, iconColor) = when (variant) {
            ArcluneThemeVariant.AERO -> Color.parseColor("#2039D6D0") to Color.parseColor("#8039D6D0")
            ArcluneThemeVariant.CRIMSON -> Color.parseColor("#2A1E24") to Color.parseColor("#66C2183A")
            else -> Color.parseColor("#EDE8E0") to Color.parseColor("#661A1815")
        }

        paint.color = bgColor
        paint.style = Paint.Style.FILL
        val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, paint)

        paint.color = iconColor
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = sizePx * 0.04f
        canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx * 0.22f, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx * 0.07f, paint)

        return output
    }

    internal fun resolveWidgetAccentArgb(
        song: Song?,
        rawArtworkBitmap: Bitmap?,
        variant: ArcluneThemeVariant
    ): Int {
        val uriStr = song?.artworkUri?.toString()
        val cachedOrExtracted = when {
            rawArtworkBitmap != null -> ArtworkPaletteExtractor.extractFromBitmap(uriStr, rawArtworkBitmap).accentColor.toArgb()
            uriStr != null -> ArtworkPaletteExtractor.getCached(uriStr)?.accentColor?.toArgb()
            else -> null
        }
        return cachedOrExtracted ?: when (variant) {
            ArcluneThemeVariant.AERO -> Color.parseColor("#FF39D6D0")
            ArcluneThemeVariant.CRIMSON -> Color.parseColor("#FFC2183A")
            else -> Color.parseColor("#FF6B5B4E")
        }
    }

    internal data class WidgetVisualizerStripState(
        val visibility: Int,
        val bitmap: Bitmap?,
        val accentArgb: Int,
        val unplayedArgb: Int
    )

    internal fun resolveSnapshotBands(
        isVisualizerEnabled: Boolean,
        isPlaying: Boolean,
        visualizerSnapshot: com.arclune.domain.visualizer.VisualizerState?
    ): FloatArray? {
        return if (
            isVisualizerEnabled &&
            isPlaying &&
            visualizerSnapshot?.isActive == true &&
            SpectrumRibbonDesign.hasMeaningfulSignal(visualizerSnapshot.bands)
        ) {
            visualizerSnapshot.bands
        } else null
    }

    internal fun buildWidgetSignature(
        compactCount: Int,
        standardCount: Int,
        song: Song?,
        isPlaying: Boolean,
        variant: ArcluneThemeVariant,
        isVisualizerEnabled: Boolean,
        currentPositionMs: Long,
        durationMs: Long,
        snapshotBands: FloatArray?,
        upcomingSongs: List<Song>
    ): String {
        val progressBucket = if (durationMs > 0L) {
            ((currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * 40f).toInt()
        } else 0
        val vizHash = snapshotBands?.let { bands ->
            // Quantized band signature avoids redundant RemoteViews IPC on negligible micro-deltas
            var h = 17
            for (i in bands.indices step 3) {
                h = 31 * h + (bands[i] * 20f).toInt()
            }
            h
        } ?: 0
        return buildString {
            append(compactCount).append(':').append(standardCount).append('|')
            append(song?.id?.value).append('|').append(isPlaying).append('|')
            append(variant.name).append('|').append(isVisualizerEnabled).append('|')
            append(progressBucket).append('|').append(vizHash).append('|')
            upcomingSongs.forEach { append(it.id.value).append(',') }
        }
    }

    internal fun resolveWidgetVisualizerStripState(
        song: Song?,
        isPlaying: Boolean,
        variant: ArcluneThemeVariant,
        config: WidgetThemeConfig,
        progressFraction: Float,
        isVisualizerEnabled: Boolean,
        visualizerBands: FloatArray?,
        accentColorArgb: Int?,
        widthPx: Int,
        heightPx: Int,
        barCount: Int
    ): WidgetVisualizerStripState {
        val hasGenuineAudio = isPlaying && SpectrumRibbonDesign.hasMeaningfulSignal(visualizerBands)
        val resolvedAccent = accentColorArgb ?: resolveWidgetAccentArgb(song, null, variant)
        val unplayedArgb = if (config.isLightTheme) {
            Color.parseColor("#551A1815")
        } else {
            Color.parseColor("#4DFFFFFF")
        }
        if (!isVisualizerEnabled || song == null || !hasGenuineAudio) {
            // Do not fabricate a spectrum when disabled, idle, paused, or lacking real PCM bands.
            return WidgetVisualizerStripState(
                visibility = View.GONE,
                bitmap = null,
                accentArgb = resolvedAccent,
                unplayedArgb = unplayedArgb
            )
        }
        val stripBitmap = SpectrumRibbonDesign.renderWidgetSpectrumBitmap(
            widthPx = widthPx,
            heightPx = heightPx,
            barCount = barCount,
            bands = visualizerBands,
            isPlaying = true,
            progressFraction = progressFraction,
            accentArgb = resolvedAccent,
            unplayedArgb = unplayedArgb
        )
        return WidgetVisualizerStripState(
            visibility = View.VISIBLE,
            bitmap = stripBitmap,
            accentArgb = resolvedAccent,
            unplayedArgb = unplayedArgb
        )
    }

    private fun bindWidgetVisualizerStrip(
        views: RemoteViews,
        song: Song?,
        isPlaying: Boolean,
        variant: ArcluneThemeVariant,
        config: WidgetThemeConfig,
        progressFraction: Float,
        isVisualizerEnabled: Boolean,
        visualizerBands: FloatArray?,
        accentColorArgb: Int?,
        widthPx: Int,
        heightPx: Int,
        barCount: Int
    ) {
        val state = resolveWidgetVisualizerStripState(
            song = song,
            isPlaying = isPlaying,
            variant = variant,
            config = config,
            progressFraction = progressFraction,
            isVisualizerEnabled = isVisualizerEnabled,
            visualizerBands = visualizerBands,
            accentColorArgb = accentColorArgb,
            widthPx = widthPx,
            heightPx = heightPx,
            barCount = barCount
        )
        views.setViewVisibility(R.id.widget_visualizer_strip, state.visibility)
        if (state.visibility == View.VISIBLE && state.bitmap != null) {
            views.setImageViewBitmap(R.id.widget_visualizer_strip, state.bitmap)
        }
    }

    fun buildCompactRemoteViews(
        context: Context,
        song: Song?,
        isPlaying: Boolean,
        variant: ArcluneThemeVariant,
        artworkBitmap: Bitmap?,
        upcomingSongs: List<Song> = emptyList(),
        upcomingBitmaps: List<Bitmap?> = emptyList(),
        currentPositionMs: Long = 0L,
        durationMs: Long = 0L,
        isVisualizerEnabled: Boolean = true,
        visualizerBands: FloatArray? = null,
        accentColorArgb: Int? = null
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_player_compact)
        val config = getThemeConfig(variant)

        // Set theme background
        views.setInt(R.id.widget_root, "setBackgroundResource", config.backgroundRes)

        // Set metadata & theme colors
        views.setTextViewText(R.id.widget_title, song?.title ?: "Arclune")
        views.setTextColor(R.id.widget_title, config.titleTextColor)

        views.setTextViewText(R.id.widget_artist, song?.artist ?: "Tap to play")
        views.setTextColor(R.id.widget_artist, config.artistTextColor)

        if (!song?.album.isNullOrBlank()) {
            views.setViewVisibility(R.id.widget_album, View.VISIBLE)
            views.setTextViewText(R.id.widget_album, song?.album)
            views.setTextColor(R.id.widget_album, config.albumTextColor)
        } else {
            views.setViewVisibility(R.id.widget_album, View.GONE)
        }

        // Set artwork
        val bitmapToSet = artworkBitmap ?: createPlaceholderBitmap(256, 64f, variant)
        views.setImageViewBitmap(R.id.widget_artwork, bitmapToSet)

        // Set upcoming tracks (3 slots)
        val hasUpcoming = upcomingSongs.isNotEmpty()
        views.setViewVisibility(
            R.id.widget_upcoming_container,
            if (hasUpcoming) View.VISIBLE else View.GONE
        )

        val upcomingArtIds = listOf(
            R.id.widget_upcoming_art_1,
            R.id.widget_upcoming_art_2,
            R.id.widget_upcoming_art_3
        )

        for (i in upcomingArtIds.indices) {
            val artId = upcomingArtIds[i]
            val upcomingTrack = upcomingSongs.getOrNull(i)
            if (upcomingTrack != null) {
                views.setViewVisibility(artId, View.VISIBLE)
                val upcomingBmp = upcomingBitmaps.getOrNull(i)
                    ?: createPlaceholderBitmap(160, 40f, variant)
                views.setImageViewBitmap(artId, upcomingBmp)

                val tapIntent = Intent(context, ArcluneCompactWidgetProvider::class.java).apply {
                    action = ACTION_PLAY_UPCOMING
                    putExtra(EXTRA_SONG_ID, upcomingTrack.id.value)
                    putExtra(EXTRA_SLOT_INDEX, i)
                    data = Uri.parse("arclune://widget/compact/upcoming/$i/${upcomingTrack.id.value}")
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    300 + i,
                    tapIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(artId, pendingIntent)
            } else {
                views.setViewVisibility(artId, View.GONE)
            }
        }

        // Set progress bar hairline and shared compact spectrum strip
        val progressFraction = if (durationMs > 0) {
            (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        } else 0f
        val progressInt = (progressFraction * 1000).toInt().coerceIn(0, 1000)

        bindWidgetVisualizerStrip(
            views = views,
            song = song,
            isPlaying = isPlaying,
            variant = variant,
            config = config,
            progressFraction = progressFraction,
            isVisualizerEnabled = isVisualizerEnabled,
            visualizerBands = visualizerBands,
            accentColorArgb = accentColorArgb,
            widthPx = 360,
            heightPx = 24,
            barCount = 20
        )

        if (config.isLightTheme) {
            views.setViewVisibility(R.id.widget_progress_light, View.VISIBLE)
            views.setViewVisibility(R.id.widget_progress_dark, View.GONE)
            views.setProgressBar(R.id.widget_progress_light, 1000, progressInt, false)
        } else {
            views.setViewVisibility(R.id.widget_progress_dark, View.VISIBLE)
            views.setViewVisibility(R.id.widget_progress_light, View.GONE)
            views.setProgressBar(R.id.widget_progress_dark, 1000, progressInt, false)
        }

        // Set transport controls & hero styling
        views.setInt(R.id.widget_btn_play_pause, "setBackgroundResource", config.heroButtonBgRes)

        val playPauseRes = when {
            config.isPlayHeroDarkIcon -> if (isPlaying) R.drawable.ic_widget_pause_dark else R.drawable.ic_widget_play_dark
            else -> if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        }
        views.setImageViewResource(R.id.widget_btn_play_pause, playPauseRes)

        val prevRes = if (config.isSecondaryDarkIcon) R.drawable.ic_widget_skip_previous_dark else R.drawable.ic_widget_skip_previous
        val nextRes = if (config.isSecondaryDarkIcon) R.drawable.ic_widget_skip_next_dark else R.drawable.ic_widget_skip_next
        views.setImageViewResource(R.id.widget_btn_prev, prevRes)
        views.setImageViewResource(R.id.widget_btn_next, nextRes)

        // PendingIntents
        val prevIntent = Intent(context, ArcluneCompactWidgetProvider::class.java).apply {
            action = ACTION_PREVIOUS
        }
        views.setOnClickPendingIntent(
            R.id.widget_btn_prev,
            PendingIntent.getBroadcast(
                context,
                100,
                prevIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        val playPauseIntent = Intent(context, ArcluneCompactWidgetProvider::class.java).apply {
            action = ACTION_PLAY_PAUSE
        }
        views.setOnClickPendingIntent(
            R.id.widget_btn_play_pause,
            PendingIntent.getBroadcast(
                context,
                101,
                playPauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        val nextIntent = Intent(context, ArcluneCompactWidgetProvider::class.java).apply {
            action = ACTION_NEXT
        }
        views.setOnClickPendingIntent(
            R.id.widget_btn_next,
            PendingIntent.getBroadcast(
                context,
                102,
                nextIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            action = PlayerExpansionHub.ACTION_EXPAND_PLAYER
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            103,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_artwork, openAppPendingIntent)
        views.setOnClickPendingIntent(R.id.widget_info_container, openAppPendingIntent)

        return views
    }

    fun buildStandardRemoteViews(
        context: Context,
        song: Song?,
        isPlaying: Boolean,
        variant: ArcluneThemeVariant,
        artworkBitmap: Bitmap?,
        currentPositionMs: Long = 0L,
        durationMs: Long = 0L,
        upcomingSongs: List<Song> = emptyList(),
        upcomingBitmaps: List<Bitmap?> = emptyList(),
        isVisualizerEnabled: Boolean = true,
        visualizerBands: FloatArray? = null,
        accentColorArgb: Int? = null
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_player_standard)
        val config = getThemeConfig(variant)

        // Set theme background
        views.setInt(R.id.widget_root, "setBackgroundResource", config.backgroundRes)

        // Set metadata & theme colors
        views.setTextViewText(R.id.widget_title, song?.title ?: "Arclune")
        views.setTextColor(R.id.widget_title, config.titleTextColor)

        views.setTextViewText(R.id.widget_artist, song?.artist ?: "Offline-first player")
        views.setTextColor(R.id.widget_artist, config.artistTextColor)

        views.setTextViewText(R.id.widget_album, song?.album ?: "")
        views.setTextColor(R.id.widget_album, config.albumTextColor)

        // Set artwork
        val bitmapToSet = artworkBitmap ?: createPlaceholderBitmap(256, 64f, variant)
        views.setImageViewBitmap(R.id.widget_artwork, bitmapToSet)

        // Set upcoming tracks row
        val hasUpcoming = upcomingSongs.isNotEmpty()
        views.setViewVisibility(
            R.id.widget_upcoming_container,
            if (hasUpcoming) View.VISIBLE else View.GONE
        )

        val upcomingItemIds = listOf(
            R.id.widget_upcoming_item_1,
            R.id.widget_upcoming_item_2,
            R.id.widget_upcoming_item_3
        )
        val upcomingArtIds = listOf(
            R.id.widget_upcoming_art_1,
            R.id.widget_upcoming_art_2,
            R.id.widget_upcoming_art_3
        )
        val upcomingTitleIds = listOf(
            R.id.widget_upcoming_title_1,
            R.id.widget_upcoming_title_2,
            R.id.widget_upcoming_title_3
        )
        val upcomingArtistIds = listOf(
            R.id.widget_upcoming_artist_1,
            R.id.widget_upcoming_artist_2,
            R.id.widget_upcoming_artist_3
        )

        for (i in upcomingItemIds.indices) {
            val itemId = upcomingItemIds[i]
            val artId = upcomingArtIds[i]
            val titleId = upcomingTitleIds[i]
            val artistId = upcomingArtistIds[i]
            val upcomingTrack = upcomingSongs.getOrNull(i)

            if (upcomingTrack != null) {
                views.setViewVisibility(itemId, View.VISIBLE)
                val upcomingBmp = upcomingBitmaps.getOrNull(i)
                    ?: createPlaceholderBitmap(160, 40f, variant)
                views.setImageViewBitmap(artId, upcomingBmp)
                views.setTextViewText(titleId, upcomingTrack.title)
                views.setTextColor(titleId, config.titleTextColor)
                views.setTextViewText(artistId, upcomingTrack.artist)
                views.setTextColor(artistId, config.artistTextColor)

                val tapIntent = Intent(context, ArcluneStandardWidgetProvider::class.java).apply {
                    action = ACTION_PLAY_UPCOMING
                    putExtra(EXTRA_SONG_ID, upcomingTrack.id.value)
                    putExtra(EXTRA_SLOT_INDEX, i)
                    data = Uri.parse("arclune://widget/standard/upcoming/$i/${upcomingTrack.id.value}")
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    400 + i,
                    tapIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(itemId, pendingIntent)
            } else {
                views.setViewVisibility(itemId, View.GONE)
            }
        }

        // Set progress bar hairline and shared compact spectrum strip
        val progressFraction = if (durationMs > 0) {
            (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        } else 0f
        val progressInt = (progressFraction * 1000).toInt().coerceIn(0, 1000)

        bindWidgetVisualizerStrip(
            views = views,
            song = song,
            isPlaying = isPlaying,
            variant = variant,
            config = config,
            progressFraction = progressFraction,
            isVisualizerEnabled = isVisualizerEnabled,
            visualizerBands = visualizerBands,
            accentColorArgb = accentColorArgb,
            widthPx = 480,
            heightPx = 36,
            barCount = 28
        )

        if (config.isLightTheme) {
            views.setViewVisibility(R.id.widget_progress_light, View.VISIBLE)
            views.setViewVisibility(R.id.widget_progress_dark, View.GONE)
            views.setProgressBar(R.id.widget_progress_light, 1000, progressInt, false)
        } else {
            views.setViewVisibility(R.id.widget_progress_dark, View.VISIBLE)
            views.setViewVisibility(R.id.widget_progress_light, View.GONE)
            views.setProgressBar(R.id.widget_progress_dark, 1000, progressInt, false)
        }

        // Set transport controls & hero styling
        views.setInt(R.id.widget_btn_play_pause, "setBackgroundResource", config.heroButtonBgRes)

        val playPauseRes = when {
            config.isPlayHeroDarkIcon -> if (isPlaying) R.drawable.ic_widget_pause_dark else R.drawable.ic_widget_play_dark
            else -> if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        }
        views.setImageViewResource(R.id.widget_btn_play_pause, playPauseRes)

        val prevRes = if (config.isSecondaryDarkIcon) R.drawable.ic_widget_skip_previous_dark else R.drawable.ic_widget_skip_previous
        val nextRes = if (config.isSecondaryDarkIcon) R.drawable.ic_widget_skip_next_dark else R.drawable.ic_widget_skip_next
        views.setImageViewResource(R.id.widget_btn_prev, prevRes)
        views.setImageViewResource(R.id.widget_btn_next, nextRes)

        // PendingIntents
        val prevIntent = Intent(context, ArcluneStandardWidgetProvider::class.java).apply {
            action = ACTION_PREVIOUS
        }
        views.setOnClickPendingIntent(
            R.id.widget_btn_prev,
            PendingIntent.getBroadcast(
                context,
                201,
                prevIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        val playPauseIntent = Intent(context, ArcluneStandardWidgetProvider::class.java).apply {
            action = ACTION_PLAY_PAUSE
        }
        views.setOnClickPendingIntent(
            R.id.widget_btn_play_pause,
            PendingIntent.getBroadcast(
                context,
                202,
                playPauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        val nextIntent = Intent(context, ArcluneStandardWidgetProvider::class.java).apply {
            action = ACTION_NEXT
        }
        views.setOnClickPendingIntent(
            R.id.widget_btn_next,
            PendingIntent.getBroadcast(
                context,
                203,
                nextIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            action = PlayerExpansionHub.ACTION_EXPAND_PLAYER
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            200,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_artwork, openAppPendingIntent)
        views.setOnClickPendingIntent(R.id.widget_info_container, openAppPendingIntent)

        return views
    }
}

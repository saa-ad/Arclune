package com.arclune.ui.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Base AppWidgetProvider handling transport control intents and state refresh for Arclune widgets.
 */
abstract class ArcluneBaseWidgetProvider : AppWidgetProvider() {

    private val providerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return

        when (action) {
            ArcluneWidgetUpdater.ACTION_PLAY_PAUSE,
            ArcluneWidgetUpdater.ACTION_NEXT,
            ArcluneWidgetUpdater.ACTION_PREVIOUS,
            ArcluneWidgetUpdater.ACTION_PLAY_UPCOMING -> {
                val pendingResult = goAsync()
                providerScope.launch {
                    try {
                        val entryPoint = EntryPointAccessors.fromApplication(
                            context.applicationContext,
                            ArcluneWidgetEntryPoint::class.java
                        )
                        val controller = entryPoint.playbackController()
                        val queueManager = entryPoint.queueManager()
                        when (action) {
                            ArcluneWidgetUpdater.ACTION_PLAY_PAUSE -> {
                                if (controller.playbackState.value.isPlaying) {
                                    controller.pause()
                                } else {
                                    controller.resume()
                                }
                            }
                            ArcluneWidgetUpdater.ACTION_NEXT -> {
                                controller.skipNext()
                            }
                            ArcluneWidgetUpdater.ACTION_PREVIOUS -> {
                                controller.skipPrevious()
                            }
                            ArcluneWidgetUpdater.ACTION_PLAY_UPCOMING -> {
                                val songId = intent.getStringExtra(ArcluneWidgetUpdater.EXTRA_SONG_ID)
                                if (!songId.isNullOrEmpty()) {
                                    val currentQueue = queueManager.queue
                                    val targetIndex = currentQueue.indexOfFirst { it.id.value == songId }
                                    if (targetIndex >= 0) {
                                        controller.playQueueIndex(targetIndex)
                                        val targetSong = currentQueue[targetIndex]
                                        val upcoming = queueManager.getUpcomingTracks(3)
                                        ArcluneWidgetUpdater.updateAllWidgets(
                                            context,
                                            targetSong,
                                            true,
                                            0L,
                                            targetSong.durationMs,
                                            upcoming
                                        )
                                    } else {
                                        android.util.Log.w("ArcluneWidgetProvider", "Upcoming song $songId not found in active queue")
                                    }
                                }
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("ArcluneWidgetProvider", "Error executing widget action: $action", e)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val pendingResult = goAsync()
        providerScope.launch {
            try {
                val entryPoint = EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    ArcluneWidgetEntryPoint::class.java
                )
                val controller = entryPoint.playbackController()
                val queueManager = entryPoint.queueManager()
                val state = controller.playbackState.value
                val upcoming = queueManager.getUpcomingTracks(3)
                ArcluneWidgetUpdater.updateAllWidgets(
                    context,
                    state.currentSong,
                    state.isPlaying,
                    state.currentPositionMs,
                    state.durationMs,
                    upcoming
                )
            } catch (e: Exception) {
                android.util.Log.w("ArcluneWidgetProvider", "Error updating widgets onUpdate", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * Compact 4x1 player widget provider.
 */
class ArcluneCompactWidgetProvider : ArcluneBaseWidgetProvider()

/**
 * Standard 4x2 player widget provider with full transport controls.
 */
class ArcluneStandardWidgetProvider : ArcluneBaseWidgetProvider()

package com.arclune.core.util

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.arclune.data.db.AppUsageSessionEntity
import com.arclune.domain.repository.ActivityStatsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ForegroundAppUsageTracker @Inject constructor(
    private val statsRepository: ActivityStatsRepository
) : Application.ActivityLifecycleCallbacks {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var startedActivities = 0
    private var foregroundStartTime = 0L

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
        if (startedActivities == 1) {
            foregroundStartTime = System.currentTimeMillis()
        }
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0 && foregroundStartTime > 0L) {
            val endTime = System.currentTimeMillis()
            val duration = endTime - foregroundStartTime
            val start = foregroundStartTime
            foregroundStartTime = 0L
            if (duration >= 1000L) {
                scope.launch {
                    try {
                        statsRepository.recordAppUsageSession(
                            AppUsageSessionEntity(
                                startTime = start,
                                endTime = endTime,
                                durationMs = duration
                            )
                        )
                    } catch (_: Exception) {}
                }
            }
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}

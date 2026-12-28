package com.arclune.core.util

import android.os.SystemClock
import kotlin.math.abs

/**
 * Coordinates manual seek position ownership between UI scrubbers, [PlaybackControllerImpl],
 * asynchronous Media3 Binder IPC updates, and periodic playback position ticks.
 *
 * Eliminates backward/forward micro-stutters caused by stale pre-seek `player.currentPosition`
 * snapshots arriving after `seekTo(targetMs)` is issued, while keeping reconciliation strictly
 * bounded by track changes, target convergence, seek discontinuities, and a hard timeout so
 * an unreachable or failed seek can never report a false position indefinitely.
 */
internal class SeekPositionReconciler(
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val staleHoldTimeoutMs: Long = DEFAULT_STALE_HOLD_TIMEOUT_MS
) {
    @Volatile
    var pendingTargetMs: Long? = null
        private set

    private var preSeekPositionMs: Long = 0L
    private var pendingSongId: String? = null
    private var seekIssuedAtMs: Long = 0L

    val hasPendingSeek: Boolean
        get() = pendingTargetMs != null

    /**
     * Records a newly requested seek target from [preSeekPosMs] for [songId].
     * Returns the sanitized non-negative target position.
     */
    @Synchronized
    fun beginSeek(targetMs: Long, preSeekPosMs: Long, songId: String?): Long {
        val sanitizedTarget = targetMs.coerceAtLeast(0L)
        pendingTargetMs = sanitizedTarget
        preSeekPositionMs = preSeekPosMs.coerceAtLeast(0L)
        pendingSongId = songId
        seekIssuedAtMs = clockMs()
        return sanitizedTarget
    }

    /**
     * Clears any pending seek expectation (e.g. on track transition or queue clear).
     */
    @Synchronized
    fun clear() {
        pendingTargetMs = null
        pendingSongId = null
        preSeekPositionMs = 0L
        seekIssuedAtMs = 0L
    }

    /**
     * Reconciles a player- or state-reported [reportedPositionMs] against any active pending seek.
     *
     * @param isSeekDiscontinuity true when the update originated from `Player.EVENT_POSITION_DISCONTINUITY`
     *   caused by a seek completion on the underlying player.
     */
    @Synchronized
    fun resolvePosition(
        reportedPositionMs: Long,
        songId: String?,
        isSeekDiscontinuity: Boolean = false
    ): Long {
        val reported = reportedPositionMs.coerceAtLeast(0L)
        val target = pendingTargetMs ?: return reported

        // 1. Active track changed: old seek belongs to the previous track.
        if (pendingSongId != null && songId != pendingSongId) {
            clear()
            return reported
        }

        // 2. Bounded hold timeout: never misreport position if the underlying seek failed/stalled.
        val elapsedMs = (clockMs() - seekIssuedAtMs).coerceAtLeast(0L)
        if (elapsedMs >= staleHoldTimeoutMs) {
            clear()
            return reported
        }

        val seekDelta = abs(target - preSeekPositionMs)
        val targetTolerance = (seekDelta / 3L).coerceIn(MIN_TARGET_TOLERANCE_MS, MAX_TARGET_TOLERANCE_MS)
        val distToTarget = abs(reported - target)
        val distToPreSeek = abs(reported - preSeekPositionMs)

        // 3. Reported position converged at or near the requested target.
        if (distToTarget <= targetTolerance) {
            clear()
            return reported
        }

        // 4. Seek discontinuity that clearly settled near the target (e.g. coarse keyframe or boundary clamp)
        // rather than echoing the pre-seek position from an earlier superseded seek.
        if (isSeekDiscontinuity && distToTarget <= KEYFRAME_SNAP_TOLERANCE_MS && distToTarget < distToPreSeek) {
            clear()
            return reported
        }

        // 5. Reject stale pre-seek position update and keep holding requested target smoothly.
        return target
    }

    companion object {
        const val DEFAULT_STALE_HOLD_TIMEOUT_MS = 1200L
        private const val MIN_TARGET_TOLERANCE_MS = 250L
        private const val MAX_TARGET_TOLERANCE_MS = 1500L
        private const val KEYFRAME_SNAP_TOLERANCE_MS = 3000L
    }
}

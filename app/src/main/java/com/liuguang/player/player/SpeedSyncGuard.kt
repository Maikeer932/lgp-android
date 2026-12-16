package com.liuguang.player.player

import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

data class SpeedMonitorSample(
    val avsyncSec: Double,
    val audioPtsSec: Double,
    val estimatedVfFps: Double,
    val containerFps: Double,
    val activeSpeed: Double,
    val nowMs: Long,
)

data class SpeedMonitorAction(
    val shouldCatchUpSeek: Boolean = false,
    val catchUpTargetSec: Double = 0.0,
    val downgradedSpeed: Double? = null,
    val downgradeNotice: String? = null,
    val targetFps: Double = 0.0,
    val catchUpCount: Int = 0,
)

/**
 * Monitors A/V sync drift and effective frame rate during speed-up playback (> 1.0x):
 * 1. Catch-up seek (absolute+keyframes) if |avsync| > 0.30s with 1s cooldown.
 * 2. Release align seek (absolute+exact) if |avsync| > 0.15s on release.
 * 3. Auto speed downgrade (3x -> 2x -> 1.5x) if estimatedVfFps / min(containerFps * speed, 60) < 0.8
 *    for 2 consecutive seconds; remembers the highest smooth speed for the current playback.
 */
class SpeedSyncGuard {
    var lastCatchUpMs: Long = Long.MIN_VALUE / 2
        private set

    var catchUpCount: Int = 0
        private set

    var maxSmoothSpeedForPlayback: Double = 3.0
        private set

    private var lowFpsStartMs: Long = 0L

    fun onLongPressStart() {
        lowFpsStartMs = 0L
    }

    fun initialLongPressSpeed(): Double = min(2.0, maxSmoothSpeedForPlayback)

    fun clampRequestedSpeed(requested: Double): Double =
        min(requested, maxSmoothSpeedForPlayback)

    fun evaluateTick(sample: SpeedMonitorSample): SpeedMonitorAction {
        var doCatchUp = false
        var catchUpTarget = 0.0

        // 1. A/V sync drift catch-up (with 1s cooldown)
        if (
            sample.activeSpeed > 1.0 &&
            abs(sample.avsyncSec) > CATCHUP_AVSYNC_THRESHOLD_SEC &&
            sample.audioPtsSec > 0.0 &&
            (sample.nowMs - lastCatchUpMs) >= CATCHUP_COOLDOWN_MS
        ) {
            doCatchUp = true
            catchUpTarget = sample.audioPtsSec
            lastCatchUpMs = sample.nowMs
            catchUpCount++
        }

        // 2. Auto speed downgrade if actual vf fps stays < 80% of target for 2 consecutive seconds
        val targetFps = if (sample.containerFps > 1.0 && sample.activeSpeed > 1.0) {
            min(sample.containerFps * sample.activeSpeed, DISPLAY_FPS_CAP)
        } else {
            0.0
        }

        var downgradedSpeed: Double? = null
        var notice: String? = null

        if (targetFps > 0.0 && sample.activeSpeed > MIN_AUTO_SPEED) {
            val ratio = sample.estimatedVfFps / targetFps
            if (ratio < FPS_RATIO_THRESHOLD) {
                if (lowFpsStartMs == 0L) {
                    lowFpsStartMs = sample.nowMs
                } else if (sample.nowMs - lowFpsStartMs >= FPS_LOW_DURATION_MS) {
                    val nextSpeed = nextLowerSpeed(sample.activeSpeed)
                    if (nextSpeed < sample.activeSpeed) {
                        downgradedSpeed = nextSpeed
                        maxSmoothSpeedForPlayback = min(maxSmoothSpeedForPlayback, nextSpeed)
                        notice = "已降到 ${formatSpeedShort(nextSpeed)}（此片手机跟不上 ${formatSpeedShort(sample.activeSpeed)}）"
                        lowFpsStartMs = 0L
                    }
                }
            } else {
                lowFpsStartMs = 0L
            }
        } else {
            lowFpsStartMs = 0L
        }

        return SpeedMonitorAction(
            shouldCatchUpSeek = doCatchUp,
            catchUpTargetSec = catchUpTarget,
            downgradedSpeed = downgradedSpeed,
            downgradeNotice = notice,
            targetFps = targetFps,
            catchUpCount = catchUpCount,
        )
    }

    /**
     * Called right when the user releases long-press speed.
     * Returns the exact audio PTS to seek to if |avsync| > 0.15s, or null if already in sync.
     */
    fun evaluateReleaseAlign(
        avsyncSec: Double,
        audioPtsSec: Double,
        fallbackPosSec: Double,
    ): Double? {
        lowFpsStartMs = 0L
        if (abs(avsyncSec) <= RELEASE_ALIGN_AVSYNC_THRESHOLD_SEC) return null
        return if (audioPtsSec > 0.0) audioPtsSec else fallbackPosSec.coerceAtLeast(0.0)
    }

    private fun nextLowerSpeed(current: Double): Double = when {
        current > 2.01 -> 2.0
        current > 1.51 -> 1.5
        else -> 1.5
    }

    companion object {
        const val CATCHUP_AVSYNC_THRESHOLD_SEC = 0.30
        const val CATCHUP_COOLDOWN_MS = 1_000L
        const val RELEASE_ALIGN_AVSYNC_THRESHOLD_SEC = 0.15
        const val FPS_RATIO_THRESHOLD = 0.80
        const val FPS_LOW_DURATION_MS = 2_000L
        const val DISPLAY_FPS_CAP = 60.0
        const val MIN_AUTO_SPEED = 1.5

        fun formatSpeedShort(speed: Double): String =
            if (speed == speed.toInt().toDouble()) {
                "${speed.toInt()}x"
            } else {
                String.format(Locale.US, "%.1fx", speed)
            }
    }
}

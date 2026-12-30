package com.liuguang.player.player

import kotlin.math.abs

enum class GestureDirection {
    NONE,
    HORIZONTAL_SEEK,
    LEFT_BRIGHTNESS,
    RIGHT_VOLUME,
}

object PlayerGestureMath {
    const val MIN_FULL_SCREEN_SEEK_SEC = 90.0
    const val MAX_FULL_SCREEN_SEEK_SEC = 600.0
    const val CANCEL_SEEK_THRESHOLD_SEC = 1.0

    /**
     * Locks gesture direction once movement exceeds [thresholdPx] (typically 16dp).
     * Once a non-NONE direction is returned by the caller, subsequent drags stay locked to it.
     */
    fun determineGestureDirection(
        dxPx: Float,
        dyPx: Float,
        startX: Float,
        containerWidthPx: Float,
        thresholdPx: Float,
    ): GestureDirection {
        if (abs(dxPx) < thresholdPx && abs(dyPx) < thresholdPx) {
            return GestureDirection.NONE
        }
        if (abs(dxPx) >= abs(dyPx)) {
            return GestureDirection.HORIZONTAL_SEEK
        }
        return if (startX < containerWidthPx / 2f) {
            GestureDirection.LEFT_BRIGHTNESS
        } else {
            GestureDirection.RIGHT_VOLUME
        }
    }

    /**
     * Full-screen horizontal drag distance corresponds to 1/10 of total duration,
     * clamped between 90 seconds (1.5 min) and 600 seconds (10 min).
     */
    fun fullScreenSeekSeconds(durationSec: Double): Double {
        if (!durationSec.isFinite() || durationSec <= 0.0) return MIN_FULL_SCREEN_SEEK_SEC
        return (durationSec / 10.0).coerceIn(MIN_FULL_SCREEN_SEEK_SEC, MAX_FULL_SCREEN_SEEK_SEC)
    }

    fun calculateSeekDeltaSeconds(
        dxPx: Float,
        containerWidthPx: Float,
        durationSec: Double,
    ): Double {
        if (containerWidthPx <= 0f || !durationSec.isFinite() || durationSec <= 0.0) return 0.0
        val fraction = dxPx.toDouble() / containerWidthPx.toDouble()
        return fraction * fullScreenSeekSeconds(durationSec)
    }

    fun calculateTargetSeekSeconds(
        startPosSec: Double,
        dxPx: Float,
        containerWidthPx: Float,
        durationSec: Double,
    ): Double {
        val delta = calculateSeekDeltaSeconds(dxPx, containerWidthPx, durationSec)
        return (startPosSec + delta).coerceIn(0.0, durationSec.coerceAtLeast(0.0))
    }

    fun isSeekCancelled(deltaSec: Double): Boolean =
        abs(deltaSec) < CANCEL_SEEK_THRESHOLD_SEC

    /**
     * Formats signed seek delta like "+1:25" or "-0:12".
     */
    fun formatSignedDelta(deltaSec: Double): String {
        val total = abs(deltaSec).toLong()
        val sign = if (deltaSec >= 0.0) "+" else "-"
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val seconds = total % 60
        return if (hours > 0) {
            "%s%d:%02d:%02d".format(sign, hours, minutes, seconds)
        } else {
            "%s%d:%02d".format(sign, minutes, seconds)
        }
    }
}

/**
 * Manages per-playback persistent speed (resets to 1.0 on exit) and temporary long-press speed
 * (default 2.0x; drag left/right while holding switches between 1.5x / 2.0x / 3.0x; release
 * always restores [baseSpeed]).
 */
class PlaybackSpeedSession(
    initialBaseSpeed: Double = 1.0,
) {
    var baseSpeed: Double = initialBaseSpeed
        private set

    var isLongPressActive: Boolean = false
        private set

    var longPressSpeed: Double = DEFAULT_LONG_PRESS_SPEED
        private set

    private var longPressAnchorSpeed: Double = DEFAULT_LONG_PRESS_SPEED

    val activeSpeed: Double
        get() = if (isLongPressActive) longPressSpeed else baseSpeed

    fun setBaseSpeed(speed: Double): Double {
        baseSpeed = speed.coerceIn(0.5, 3.0)
        return activeSpeed
    }

    fun startLongPress(initialSpeed: Double = DEFAULT_LONG_PRESS_SPEED): Double {
        isLongPressActive = true
        val clamped = initialSpeed.coerceIn(1.5, 3.0)
        longPressAnchorSpeed = clamped
        longPressSpeed = clamped
        return activeSpeed
    }

    fun overrideLongPressSpeed(speed: Double): Double {
        if (!isLongPressActive) return activeSpeed
        longPressSpeed = speed.coerceIn(1.5, 3.0)
        return activeSpeed
    }

    fun updateLongPressDrag(dxFromAnchorPx: Float, stepPx: Float): Double {
        if (!isLongPressActive) return activeSpeed
        val threshold = stepPx.coerceAtLeast(1f)
        val anchorIdx = LONG_PRESS_TIERS.indices.minByOrNull {
            abs(LONG_PRESS_TIERS[it] - longPressAnchorSpeed)
        } ?: 1
        val stepDelta = (dxFromAnchorPx / threshold).toInt()
        val targetIdx = (anchorIdx + stepDelta).coerceIn(0, LONG_PRESS_TIERS.lastIndex)
        longPressSpeed = LONG_PRESS_TIERS[targetIdx]
        return activeSpeed
    }

    fun endLongPress(): Double {
        isLongPressActive = false
        longPressAnchorSpeed = DEFAULT_LONG_PRESS_SPEED
        longPressSpeed = DEFAULT_LONG_PRESS_SPEED
        return activeSpeed
    }

    companion object {
        const val DEFAULT_LONG_PRESS_SPEED = 2.0
        val LONG_PRESS_TIERS = listOf(1.5, 2.0, 3.0)
        val PRESET_SPEEDS = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0)
    }
}

package com.liuguang.player.data

import kotlin.math.max
import kotlin.math.roundToLong

object TimeTicks {
    const val TICKS_PER_SECOND: Long = 10_000_000L

    fun secondsToTicks(seconds: Double): Long {
        if (!seconds.isFinite() || seconds <= 0.0) return 0L
        return (seconds * TICKS_PER_SECOND).roundToLong()
    }

    fun ticksToSeconds(ticks: Long): Double {
        if (ticks <= 0L) return 0.0
        return ticks.toDouble() / TICKS_PER_SECOND.toDouble()
    }

    fun formatSeconds(totalSeconds: Long): String {
        val sec = max(0L, totalSeconds)
        val hours = sec / 3600L
        val minutes = (sec % 3600L) / 60L
        val seconds = sec % 60L
        return if (hours > 0L) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }

    fun formatTicks(ticks: Long?): String {
        if (ticks == null || ticks <= 0L) return "00:00"
        return formatSeconds(ticks / TICKS_PER_SECOND)
    }
}

package com.liuguang.player.player

import com.liuguang.player.data.EmbyChapter
import com.liuguang.player.data.TimeTicks

/**
 * Progress reporting cadence & coalescing policy:
 * - Periodic tick every 30 seconds (keeps a 5-minute session at <= 10 progress reports).
 * - Immediate report on explicit user events (pause, seek release, track switch).
 * - Events within the same 1000ms window are coalesced into a single report.
 */
class ProgressReportPolicy(
    private val periodicIntervalMs: Long = PERIODIC_INTERVAL_MS,
    private val coalesceWindowMs: Long = COALESCE_WINDOW_MS,
) {
    private var lastReportedAtMs: Long = 0L

    fun reset() {
        lastReportedAtMs = 0L
    }

    fun shouldReportPeriodic(nowMs: Long): Boolean {
        if (lastReportedAtMs > 0L && (nowMs - lastReportedAtMs) < periodicIntervalMs) {
            return false
        }
        lastReportedAtMs = nowMs
        return true
    }

    fun shouldReportEvent(nowMs: Long): Boolean {
        if (lastReportedAtMs > 0L && (nowMs - lastReportedAtMs) < coalesceWindowMs) {
            return false
        }
        lastReportedAtMs = nowMs
        return true
    }

    companion object {
        const val PERIODIC_INTERVAL_MS: Long = 30_000L
        const val COALESCE_WINDOW_MS: Long = 1_000L
    }
}

/**
 * Detects repeated buffering stalls (>= 3 stalls within a rolling 60-second window)
 * while playing at Original quality, prompting the user at most once per item.
 */
class StallDetector(
    private val windowMs: Long = 60_000L,
    private val thresholdCount: Int = 3,
) {
    private val stallTimestamps = ArrayDeque<Long>()
    private var promptedForCurrentItem = false

    fun resetForNewItem() {
        stallTimestamps.clear()
        promptedForCurrentItem = false
    }

    /**
     * Records a non-seek buffering stall at [nowMs]. Returns true ONLY when the prompt
     * should be displayed right now (at most once per item, only when playing Original quality).
     */
    fun recordStall(nowMs: Long, isOriginalQuality: Boolean): Boolean {
        if (!isOriginalQuality || promptedForCurrentItem) return false
        stallTimestamps.addLast(nowMs)
        while (stallTimestamps.isNotEmpty() && (nowMs - stallTimestamps.first()) > windowMs) {
            stallTimestamps.removeFirst()
        }
        if (stallTimestamps.size >= thresholdCount) {
            promptedForCurrentItem = true
            return true
        }
        return false
    }
}

data class IntroRange(
    val startSec: Double,
    val endSec: Double,
)

/**
 * Extracts IntroStart..IntroEnd chapter range from Emby/Jellyfin chapter markers.
 */
object IntroSkipDetector {
    fun findIntroRange(chapters: List<EmbyChapter>): IntroRange? {
        if (chapters.isEmpty()) return null
        val sorted = chapters.sortedBy { it.startPositionTicks }
        val startIdx = sorted.indexOfFirst {
            it.markerType.equals("IntroStart", ignoreCase = true)
        }
        if (startIdx < 0) return null
        val startSec = TimeTicks.ticksToSeconds(sorted[startIdx].startPositionTicks)
        val explicitEnd = sorted.drop(startIdx + 1).firstOrNull {
            it.markerType.equals("IntroEnd", ignoreCase = true)
        }
        val endTicks = explicitEnd?.startPositionTicks
            ?: sorted.getOrNull(startIdx + 1)?.startPositionTicks
            ?: return null
        val endSec = TimeTicks.ticksToSeconds(endTicks)
        if (endSec <= startSec + 1.0) return null
        return IntroRange(startSec = startSec, endSec = endSec)
    }

    fun shouldShowSkipButton(range: IntroRange?, positionSec: Double): Boolean {
        if (range == null) return false
        return positionSec >= range.startSec && positionSec < range.endSec - 0.5
    }
}

/**
 * Decides when to show the "Up Next" prompt (last 10 seconds before EOF) and when to
 * auto-advance to the next episode.
 */
object AutoNextEpisodePolicy {
    const val PROMPT_BEFORE_END_SEC = 10.0
    const val MIN_DURATION_SEC = 30.0

    fun shouldShowCountdown(
        hasNextEpisode: Boolean,
        cancelledByUser: Boolean,
        positionSec: Double,
        durationSec: Double,
    ): Boolean {
        if (!hasNextEpisode || cancelledByUser) return false
        if (durationSec < MIN_DURATION_SEC) return false
        val remaining = durationSec - positionSec
        return remaining in 0.0..PROMPT_BEFORE_END_SEC
    }

    fun remainingSeconds(positionSec: Double, durationSec: Double): Int {
        val rem = (durationSec - positionSec).coerceAtLeast(0.0)
        return kotlin.math.ceil(rem).toInt().coerceIn(0, 10)
    }

    fun shouldAutoAdvanceOnEof(
        hasNextEpisode: Boolean,
        cancelledByUser: Boolean,
    ): Boolean = hasNextEpisode && !cancelledByUser
}

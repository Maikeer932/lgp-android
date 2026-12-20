package com.liuguang.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedSyncGuardTest {
    @Test
    fun normalSpeedDriftNeverSeeksAndEmergencyDowngradesThenSeeks() {
        val guard = SpeedSyncGuard()
        guard.onLongPressStart()
        fun sample(avsync: Double, pts: Double, now: Long, speed: Double = 2.0, fps: Double = 60.0) = SpeedMonitorSample(
            avsyncSec = avsync,
            audioPtsSec = pts,
            estimatedVfFps = 59.0,
            containerFps = fps,
            activeSpeed = speed,
            nowMs = now,
        )

        // 0.5.6 回归：旧阈值下 0.42s/0.50s 漂移每秒 seek 一次，现在交给 mpv 丢帧，绝不 seek
        assertFalse(guard.evaluateTick(sample(0.42, 102.0, 1_500L)).shouldCatchUpSeek)
        assertFalse(guard.evaluateTick(sample(0.50, 103.0, 2_000L)).shouldCatchUpSeek)
        assertFalse(guard.evaluateTick(sample(1.20, 104.0, 2_500L)).shouldCatchUpSeek)
        assertEquals(0, guard.catchUpCount)

        // 单次严重漂移不算失控，可能是瞬时采样
        assertFalse(guard.evaluateTick(sample(2.0, 110.0, 3_000L)).shouldCatchUpSeek)
        // 自己收回来就清零
        assertFalse(guard.evaluateTick(sample(0.4, 111.0, 3_500L)).shouldCatchUpSeek)

        // 0.5.7 回归：4K 60fps 下 estimatedVfFps=59 对 60Hz 上限看不出过载，
        // 连续两次 >1.5s 漂移在 2x 下优先自动降档到 1.5x（不硬 seek）
        assertFalse(guard.evaluateTick(sample(2.0, 120.0, 4_000L, speed = 2.0)).shouldCatchUpSeek)
        val down = guard.evaluateTick(sample(2.2, 121.0, 4_500L, speed = 2.0))
        assertFalse(down.shouldCatchUpSeek)
        assertEquals(1.5, down.downgradedSpeed!!, 0.001)
        assertEquals(1.5, guard.maxSmoothSpeedForPlayback, 0.001)
        assertEquals(0, down.catchUpCount)

        // 已降到 1.5x 后若仍连续两次 >1.5s -> 兜底 seek 一次到音频 PTS
        assertFalse(guard.evaluateTick(sample(2.0, 125.0, 5_000L, speed = 1.5)).shouldCatchUpSeek)
        val a = guard.evaluateTick(sample(2.2, 126.0, 5_500L, speed = 1.5))
        assertTrue(a.shouldCatchUpSeek)
        assertEquals(126.0, a.catchUpTargetSec, 0.001)
        assertEquals(1, a.catchUpCount)

        // 5s 冷却内即使还严重漂移也不再 seek
        assertFalse(guard.evaluateTick(sample(2.0, 128.0, 6_000L, speed = 1.5)).shouldCatchUpSeek)
        assertFalse(guard.evaluateTick(sample(2.0, 129.0, 6_500L, speed = 1.5)).shouldCatchUpSeek)
        assertEquals(1, guard.catchUpCount)
    }

    @Test
    fun releaseDoesNotSeekUnlessDriftExceedsOneSecond() {
        val guard = SpeedSyncGuard()
        // 0.5.6 回归：0.28s 以前会 align seek 制造回溯感，现在只恢复速度
        assertNull(guard.evaluateReleaseAlign(avsyncSec = 0.28, audioPtsSec = 205.5, fallbackPosSec = 205.0))
        assertNull(guard.evaluateReleaseAlign(avsyncSec = -1.0, audioPtsSec = 200.0, fallbackPosSec = 200.1))

        val alignTarget = guard.evaluateReleaseAlign(avsyncSec = 1.6, audioPtsSec = 205.5, fallbackPosSec = 205.0)
        assertNotNull(alignTarget)
        assertEquals(205.5, alignTarget!!, 0.001)
    }

    @Test
    fun downgradesSpeedAfterTwoConsecutiveSecondsBelow80PercentDownTo1_5x() {
        val guard = SpeedSyncGuard()
        guard.onLongPressStart()

        // 4K60 at 2x -> targetFps = min(60*2, 60) = 60. Actual 35 fps -> ratio = 0.58 < 0.80
        val t0 = guard.evaluateTick(SpeedMonitorSample(0.05, 10.0, 35.0, 60.0, 2.0, 10_000L))
        assertNull(t0.downgradedSpeed)
        assertEquals(60.0, t0.targetFps, 0.01)

        // 1.5s later: still < 2s -> not yet downgraded
        val t1 = guard.evaluateTick(SpeedMonitorSample(0.05, 13.0, 35.0, 60.0, 2.0, 11_500L))
        assertNull(t1.downgradedSpeed)

        // 2.0s elapsed consecutively -> downgrades 2.0x -> 1.5x and remembers 1.5x max smooth speed
        val t2 = guard.evaluateTick(SpeedMonitorSample(0.05, 14.0, 35.0, 60.0, 2.0, 12_000L))
        assertEquals(1.5, t2.downgradedSpeed!!, 0.001)
        assertTrue(t2.downgradeNotice!!.contains("1.5x"))
        assertEquals(1.5, guard.maxSmoothSpeedForPlayback, 0.001)
        assertEquals(1.5, guard.initialLongPressSpeed(), 0.001)

        // At 1.5x: even if fps stays low, never downgrades below 1.5x
        guard.evaluateTick(SpeedMonitorSample(0.05, 16.0, 30.0, 60.0, 1.5, 13_000L))
        val t3 = guard.evaluateTick(SpeedMonitorSample(0.05, 19.0, 30.0, 60.0, 1.5, 15_500L))
        assertNull(t3.downgradedSpeed)
    }
}

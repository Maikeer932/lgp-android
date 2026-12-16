package com.liuguang.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedSyncGuardTest {
    @Test
    fun triggersCatchUpOnDriftAboveThresholdWithOneSecondCooldown() {
        val guard = SpeedSyncGuard()
        guard.onLongPressStart()

        // Drift 0.25s <= 0.30s -> no catch-up
        val a0 = guard.evaluateTick(
            SpeedMonitorSample(
                avsyncSec = 0.25,
                audioPtsSec = 100.0,
                estimatedVfFps = 59.0,
                containerFps = 30.0,
                activeSpeed = 2.0,
                nowMs = 1_000L,
            )
        )
        assertFalse(a0.shouldCatchUpSeek)
        assertEquals(0, a0.catchUpCount)

        // Drift 0.42s > 0.30s -> triggers catch-up to audioPts (102.0)
        val a1 = guard.evaluateTick(
            SpeedMonitorSample(
                avsyncSec = 0.42,
                audioPtsSec = 102.0,
                estimatedVfFps = 59.0,
                containerFps = 30.0,
                activeSpeed = 2.0,
                nowMs = 1_500L,
            )
        )
        assertTrue(a1.shouldCatchUpSeek)
        assertEquals(102.0, a1.catchUpTargetSec, 0.001)
        assertEquals(1, a1.catchUpCount)

        // 500ms later (within 1s cooldown) -> suppressed even though drift is still 0.50s
        val a2 = guard.evaluateTick(
            SpeedMonitorSample(
                avsyncSec = 0.50,
                audioPtsSec = 103.0,
                estimatedVfFps = 59.0,
                containerFps = 30.0,
                activeSpeed = 2.0,
                nowMs = 2_000L,
            )
        )
        assertFalse(a2.shouldCatchUpSeek)
        assertEquals(1, a2.catchUpCount)

        // 1000ms after first catch-up -> allowed again
        val a3 = guard.evaluateTick(
            SpeedMonitorSample(
                avsyncSec = 0.35,
                audioPtsSec = 104.0,
                estimatedVfFps = 59.0,
                containerFps = 30.0,
                activeSpeed = 2.0,
                nowMs = 2_500L,
            )
        )
        assertTrue(a3.shouldCatchUpSeek)
        assertEquals(104.0, a3.catchUpTargetSec, 0.001)
        assertEquals(2, a3.catchUpCount)
    }

    @Test
    fun alignsOnReleaseOnlyWhenAvsyncExceeds150Ms() {
        val guard = SpeedSyncGuard()
        assertNull(guard.evaluateReleaseAlign(avsyncSec = 0.10, audioPtsSec = 200.0, fallbackPosSec = 199.9))
        assertNull(guard.evaluateReleaseAlign(avsyncSec = -0.15, audioPtsSec = 200.0, fallbackPosSec = 200.1))

        val alignTarget = guard.evaluateReleaseAlign(avsyncSec = 0.28, audioPtsSec = 205.5, fallbackPosSec = 205.0)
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

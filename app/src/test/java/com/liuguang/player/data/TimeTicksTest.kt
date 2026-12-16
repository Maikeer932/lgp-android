package com.liuguang.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeTicksTest {
    @Test
    fun secondsToTicksMatchesEmbyScale() {
        assertEquals(0L, TimeTicks.secondsToTicks(0.0))
        assertEquals(0L, TimeTicks.secondsToTicks(-5.0))
        assertEquals(10_000_000L, TimeTicks.secondsToTicks(1.0))
        assertEquals(125_500_000_0L, TimeTicks.secondsToTicks(125.5))
    }

    @Test
    fun ticksToSecondsConvertsBack() {
        assertEquals(0.0, TimeTicks.ticksToSeconds(0L), 0.0001)
        assertEquals(0.0, TimeTicks.ticksToSeconds(-100L), 0.0001)
        assertEquals(90.0, TimeTicks.ticksToSeconds(900_000_000L), 0.0001)
    }

    @Test
    fun formatSecondsHandlesMinutesAndHours() {
        assertEquals("00:00", TimeTicks.formatSeconds(0L))
        assertEquals("02:05", TimeTicks.formatSeconds(125L))
        assertEquals("1:01:05", TimeTicks.formatSeconds(3665L))
    }
}

package com.liuguang.player.ui.lg

import com.liuguang.player.ui.components.lg.LgRollingDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class LgRollingNumberDirectionTest {

    @Test
    fun longDirectionUpDownNone() {
        assertEquals(LgRollingDirection.Up, LgRollingDirection.between(1L, 2L))
        assertEquals(LgRollingDirection.Down, LgRollingDirection.between(5L, 3L))
        assertEquals(LgRollingDirection.None, LgRollingDirection.between(4L, 4L))
    }

    @Test
    fun doubleDirectionUpDownNone() {
        assertEquals(LgRollingDirection.Up, LgRollingDirection.between(1.0, 1.5))
        assertEquals(LgRollingDirection.Down, LgRollingDirection.between(2.0, 1.25))
        assertEquals(LgRollingDirection.None, LgRollingDirection.between(1.5, 1.5))
    }
}

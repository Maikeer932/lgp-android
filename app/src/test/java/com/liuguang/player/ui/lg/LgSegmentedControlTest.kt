package com.liuguang.player.ui.lg

import com.liuguang.player.ui.components.lg.LgSegmentedLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LgSegmentedControlTest {

    @Test
    fun clampIndexHandlesBoundsAndEmpty() {
        assertEquals(-1, LgSegmentedLogic.clampIndex(0, 0))
        assertEquals(0, LgSegmentedLogic.clampIndex(-3, 3))
        assertEquals(1, LgSegmentedLogic.clampIndex(1, 3))
        assertEquals(2, LgSegmentedLogic.clampIndex(9, 3))
    }

    @Test
    fun resolveSelectionChangeReturnsNewIndexOnlyWhenChanged() {
        assertEquals(2, LgSegmentedLogic.resolveSelectionChange(currentIndex = 0, targetIndex = 2, count = 3))
        assertNull(LgSegmentedLogic.resolveSelectionChange(currentIndex = 1, targetIndex = 1, count = 3))
    }

    @Test
    fun resolveSelectionChangeClampsOutOfRangeTargetsAndIgnoresEmpty() {
        assertNull(LgSegmentedLogic.resolveSelectionChange(currentIndex = 0, targetIndex = 1, count = 0))
        assertEquals(2, LgSegmentedLogic.resolveSelectionChange(currentIndex = 0, targetIndex = 99, count = 3))
        assertNull(LgSegmentedLogic.resolveSelectionChange(currentIndex = 2, targetIndex = 99, count = 3))
    }
}

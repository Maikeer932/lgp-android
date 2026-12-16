package com.liuguang.player.ui.lg

import com.liuguang.player.ui.theme.LgMotion
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LgMotionTest {

    @Test
    fun enabledUnderNormalConditions() {
        assertTrue(
            LgMotion.isDecorativeMotionEnabled(
                animatorDurationScale = 1f,
                isPowerSaveMode = false,
            ),
        )
        assertTrue(
            LgMotion.isDecorativeMotionEnabled(
                animatorDurationScale = 0.5f,
                isPowerSaveMode = false,
            ),
        )
    }

    @Test
    fun disabledWhenAnimatorDurationScaleIsZeroOrInvalid() {
        assertFalse(
            LgMotion.isDecorativeMotionEnabled(
                animatorDurationScale = 0f,
                isPowerSaveMode = false,
            ),
        )
        assertFalse(
            LgMotion.isDecorativeMotionEnabled(
                animatorDurationScale = -1f,
                isPowerSaveMode = false,
            ),
        )
        assertFalse(
            LgMotion.isDecorativeMotionEnabled(
                animatorDurationScale = Float.NaN,
                isPowerSaveMode = false,
            ),
        )
    }

    @Test
    fun disabledWhenPowerSaveModeEnabled() {
        assertFalse(
            LgMotion.isDecorativeMotionEnabled(
                animatorDurationScale = 1f,
                isPowerSaveMode = true,
            ),
        )
    }

    @Test
    fun disabledDuringActivePlayback() {
        assertFalse(
            LgMotion.isDecorativeMotionEnabled(
                animatorDurationScale = 1f,
                isPowerSaveMode = false,
                isPlaybackActive = true,
            ),
        )
    }
}

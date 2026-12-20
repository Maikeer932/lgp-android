package com.liuguang.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PipPolicyTest {

    @Test
    fun `computeAspectRatio defaults to 16_9 when dimensions missing`() {
        assertEquals(16 to 9, PipPolicy.computeAspectRatio(0, 0, 0.0))
        assertEquals(16 to 9, PipPolicy.computeAspectRatio(-1, 1080, Double.NaN))
    }

    @Test
    fun `computeAspectRatio clamps ultra-wide and ultra-tall videos into Android PiP range`() {
        val (wideNum, wideDen) = PipPolicy.computeAspectRatio(3840, 1080, 0.0)
        val wideRatio = wideNum.toDouble() / wideDen.toDouble()
        assertTrue(wideRatio in PipPolicy.MIN_ASPECT_RATIO..PipPolicy.MAX_ASPECT_RATIO)
        assertEquals(2.38, wideRatio, 0.005)

        val (tallNum, tallDen) = PipPolicy.computeAspectRatio(720, 2400, 0.0)
        val tallRatio = tallNum.toDouble() / tallDen.toDouble()
        assertTrue(tallRatio in PipPolicy.MIN_ASPECT_RATIO..PipPolicy.MAX_ASPECT_RATIO)
        assertEquals(0.42, tallRatio, 0.005)
    }

    @Test
    fun `computeAspectRatio prefers explicit videoAspect when valid`() {
        val (num, den) = PipPolicy.computeAspectRatio(1920, 1080, 4.0 / 3.0)
        assertEquals(1.333, num.toDouble() / den.toDouble(), 0.005)
    }

    @Test
    fun `shouldAutoEnterPip requires playing, supported, no error, and not finishing`() {
        assertTrue(PipPolicy.shouldAutoEnterPip(isPlaying = true, hasError = false, isFinishing = false, pipSupported = true))
        assertFalse(PipPolicy.shouldAutoEnterPip(isPlaying = false, hasError = false, isFinishing = false, pipSupported = true))
        assertFalse(PipPolicy.shouldAutoEnterPip(isPlaying = true, hasError = true, isFinishing = false, pipSupported = true))
        assertFalse(PipPolicy.shouldAutoEnterPip(isPlaying = true, hasError = false, isFinishing = true, pipSupported = true))
        assertFalse(PipPolicy.shouldAutoEnterPip(isPlaying = true, hasError = false, isFinishing = false, pipSupported = false))
    }

    @Test
    fun `pause decisions keep playback alive during PiP onPause and pause on PiP onStop`() {
        assertFalse(PipPolicy.shouldPauseOnActivityPause(isInPipMode = true))
        assertTrue(PipPolicy.shouldPauseOnActivityPause(isInPipMode = false))
        assertTrue(PipPolicy.shouldPauseOnActivityStop(isInPipMode = true, isFinishing = false))
        assertTrue(PipPolicy.shouldPauseOnActivityStop(isInPipMode = false, isFinishing = true))
        assertFalse(PipPolicy.shouldPauseOnActivityStop(isInPipMode = false, isFinishing = false))
    }

    @Test
    fun `fixed speed button label and highlight state`() {
        assertFalse(PipPolicy.isCustomFixedSpeed(1.0))
        assertEquals("倍速", PipPolicy.formatFixedSpeedButtonLabel(1.0))
        assertTrue(PipPolicy.isCustomFixedSpeed(1.5))
        assertEquals("1.5x", PipPolicy.formatFixedSpeedButtonLabel(1.5))
        assertEquals("2.0x", PipPolicy.formatFixedSpeedButtonLabel(2.0))
        assertEquals("0.75x", PipPolicy.formatFixedSpeedButtonLabel(0.75))
        assertEquals("1.25x", PipPolicy.formatFixedSpeedButtonLabel(1.25))
    }
}

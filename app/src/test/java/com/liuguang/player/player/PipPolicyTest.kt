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

    @Test
    fun `computeFloatingWindowSize defaults to 82 percent of portrait width for 16_9`() {
        val (w, h) = PipPolicy.computeFloatingWindowSize(
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            videoWidth = 1920,
            videoHeight = 1080,
            videoAspect = 0.0,
        )
        assertEquals(886, w)
        assertEquals(498.0, h.toDouble(), 3.0)
    }

    @Test
    fun `nextFloatingWidthFraction cycles medium large extra-large`() {
        assertEquals(0.82f, PipPolicy.nextFloatingWidthFraction(0.65f), 0.001f)
        assertEquals(0.96f, PipPolicy.nextFloatingWidthFraction(0.82f), 0.001f)
        assertEquals(0.65f, PipPolicy.nextFloatingWidthFraction(0.96f), 0.001f)
    }

    @Test
    fun `clampFloatingPosition keeps window inside screen bounds`() {
        assertEquals(0 to 0, PipPolicy.clampFloatingPosition(-100, -50, 800, 450, 1080, 2400))
        assertEquals(280 to 1950, PipPolicy.clampFloatingPosition(900, 2300, 800, 450, 1080, 2400))
    }

    @Test
    fun `effectiveMiniWindowAspectMode preserves FILL and ratios, only ORIGINAL falls back to FIT`() {
        assertEquals(VideoAspectMode.FILL, PipPolicy.effectiveMiniWindowAspectMode(VideoAspectMode.FILL))
        assertEquals(VideoAspectMode.STRETCH, PipPolicy.effectiveMiniWindowAspectMode(VideoAspectMode.STRETCH))
        assertEquals(VideoAspectMode.RATIO_16_9, PipPolicy.effectiveMiniWindowAspectMode(VideoAspectMode.RATIO_16_9))
        assertEquals(VideoAspectMode.RATIO_4_3, PipPolicy.effectiveMiniWindowAspectMode(VideoAspectMode.RATIO_4_3))
        assertEquals(VideoAspectMode.FIT, PipPolicy.effectiveMiniWindowAspectMode(VideoAspectMode.FIT))
        assertEquals(VideoAspectMode.FIT, PipPolicy.effectiveMiniWindowAspectMode(VideoAspectMode.ORIGINAL))
    }

    @Test
    fun `computeMiniWindowAspectRatio keeps fullscreen 20_9 crop in FILL mode`() {
        val (num, den) = PipPolicy.computeMiniWindowAspectRatio(
            aspectMode = VideoAspectMode.FILL,
            videoWidth = 1920,
            videoHeight = 1080,
            videoAspect = 16.0 / 9.0,
            fullscreenAspect = 2400.0 / 1080.0,
        )
        assertEquals(2.222, num.toDouble() / den.toDouble(), 0.005)
    }

    @Test
    fun `computeMiniWindowSurfaceSize scales up in FILL mode when OEM clamps PiP to 16_9`() {
        val clamped = VideoAspectCalculator.computeMiniWindowSurfaceSize(
            mode = VideoAspectMode.FILL,
            containerWidthPx = 480,
            containerHeightPx = 270,
            videoWidth = 1920,
            videoHeight = 1080,
            videoAspect = 16.0 / 9.0,
            fullscreenAspect = 2400.0 / 1080.0,
        )
        // 2.222 / 1.778 = 1.25 -> 480*1.25 = 600, 270*1.25 = 338
        assertEquals(600, clamped.widthPx)
        assertEquals(338, clamped.heightPx)

        // When mini-window already matches 20:9 fullscreen aspect, no double-scale
        val matched = VideoAspectCalculator.computeMiniWindowSurfaceSize(
            mode = VideoAspectMode.FILL,
            containerWidthPx = 886,
            containerHeightPx = 399,
            videoWidth = 1920,
            videoHeight = 1080,
            videoAspect = 16.0 / 9.0,
            fullscreenAspect = 2400.0 / 1080.0,
        )
        assertEquals(886, matched.widthPx)
        assertEquals(498, matched.heightPx)
    }
}

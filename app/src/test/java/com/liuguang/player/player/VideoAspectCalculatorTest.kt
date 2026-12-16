package com.liuguang.player.player

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoAspectCalculatorTest {
    @Test
    fun computesAllSixAspectModesFor4kVideoOn2280x1080Screen() {
        val screenW = 2280
        val screenH = 1080
        val videoW = 3840
        val videoH = 2160
        val aspect = 16.0 / 9.0

        // 1. FIT: 16:9 inside 2280x1080 -> 1920x1080
        assertEquals(
            SurfaceLayoutSize(1920, 1080),
            VideoAspectCalculator.computeSurfaceSize(VideoAspectMode.FIT, screenW, screenH, videoW, videoH, aspect),
        )

        // 2. FILL: 16:9 covering 2280x1080 -> 2280x1283 (cropped vertically)
        assertEquals(
            SurfaceLayoutSize(2280, 1283),
            VideoAspectCalculator.computeSurfaceSize(VideoAspectMode.FILL, screenW, screenH, videoW, videoH, aspect),
        )

        // 3. STRETCH: fills exact screen bounds
        assertEquals(
            SurfaceLayoutSize(2280, 1080),
            VideoAspectCalculator.computeSurfaceSize(VideoAspectMode.STRETCH, screenW, screenH, videoW, videoH, aspect),
        )

        // 4. 16:9: forced 16:9 centered inside 2280x1080 -> 1920x1080
        assertEquals(
            SurfaceLayoutSize(1920, 1080),
            VideoAspectCalculator.computeSurfaceSize(VideoAspectMode.RATIO_16_9, screenW, screenH, videoW, videoH, aspect),
        )

        // 5. 4:3: forced 4:3 centered inside 2280x1080 -> 1440x1080
        assertEquals(
            SurfaceLayoutSize(1440, 1080),
            VideoAspectCalculator.computeSurfaceSize(VideoAspectMode.RATIO_4_3, screenW, screenH, videoW, videoH, aspect),
        )

        // 6. ORIGINAL: native 3840x2160 centered
        assertEquals(
            SurfaceLayoutSize(3840, 2160),
            VideoAspectCalculator.computeSurfaceSize(VideoAspectMode.ORIGINAL, screenW, screenH, videoW, videoH, aspect),
        )
    }

    @Test
    fun recomputesCorrectlyOnPortraitRotation() {
        // 16:9 video on 1080x2280 portrait screen: FIT -> 1080x608, FILL -> 4053x2280
        assertEquals(
            SurfaceLayoutSize(1080, 608),
            VideoAspectCalculator.computeSurfaceSize(VideoAspectMode.FIT, 1080, 2280, 3840, 2160, 16.0 / 9.0),
        )
        assertEquals(
            SurfaceLayoutSize(4053, 2280),
            VideoAspectCalculator.computeSurfaceSize(VideoAspectMode.FILL, 1080, 2280, 3840, 2160, 16.0 / 9.0),
        )
    }
}

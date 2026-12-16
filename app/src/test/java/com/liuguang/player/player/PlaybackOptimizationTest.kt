package com.liuguang.player.player

import com.liuguang.player.data.EmbyChapter
import com.liuguang.player.data.MediaSource
import com.liuguang.player.data.QualityLimitOption
import com.liuguang.player.data.TimeTicks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackOptimizationTest {
    @Test
    fun progressReportPolicyEnforces30sPeriodicAnd1sEventCoalescing() {
        val policy = ProgressReportPolicy()

        // First periodic report allowed
        assertTrue(policy.shouldReportPeriodic(nowMs = 30_000L))
        // Before 30s -> suppressed
        assertFalse(policy.shouldReportPeriodic(nowMs = 59_999L))
        // At +30s -> allowed
        assertTrue(policy.shouldReportPeriodic(nowMs = 60_000L))

        // Event within 1000ms of previous report -> coalesced
        assertFalse(policy.shouldReportEvent(nowMs = 60_500L))
        // Event at +1000ms -> allowed immediately
        assertTrue(policy.shouldReportEvent(nowMs = 61_000L))
        // Rapid second event within same second -> coalesced
        assertFalse(policy.shouldReportEvent(nowMs = 61_400L))
    }

    @Test
    fun streamResolverPrefersDirectPlayAndTranscodesWhenRequiredOrOverBitrateCap() {
        val directSource = MediaSource(
            id = "ms1",
            bitrate = 15_000_000L,
            supportsDirectPlay = true,
            supportsDirectStream = true,
            transcodingUrl = "/videos/100/master.m3u8?PlaySessionId=ps1",
        )

        // Original quality + DirectPlay allowed -> static direct URL
        val r1 = PlaybackStreamResolver.resolve(
            baseUrl = "https://emby.example.com/emby",
            itemId = "100",
            mediaSource = directSource,
            playSessionId = "ps1",
            token = "tok",
            qualityLimit = QualityLimitOption.ORIGINAL,
        )
        assertFalse(r1.isTranscoding)
        assertTrue(r1.url.contains("/Videos/100/stream?static=true"))

        // 20M cap >= 15M source bitrate -> still DirectPlay
        val r2 = PlaybackStreamResolver.resolve(
            baseUrl = "https://emby.example.com/emby",
            itemId = "100",
            mediaSource = directSource,
            playSessionId = "ps1",
            token = "tok",
            qualityLimit = QualityLimitOption.MBPS_20,
        )
        assertFalse(r2.isTranscoding)

        // 10M cap < 15M source bitrate -> switch to HLS transcoding
        val r3 = PlaybackStreamResolver.resolve(
            baseUrl = "https://emby.example.com/emby",
            itemId = "100",
            mediaSource = directSource,
            playSessionId = "ps1",
            token = "tok",
            qualityLimit = QualityLimitOption.MBPS_10,
            startTimeTicks = 120L * TimeTicks.TICKS_PER_SECOND,
        )
        assertTrue(r3.isTranscoding)
        assertTrue(r3.url.startsWith("https://emby.example.com/emby/videos/100/master.m3u8"))
        assertTrue(r3.url.contains("StartTimeTicks=1200000000"))

        // DirectPlay/DirectStream disallowed -> must use TranscodingUrl
        val transcodeOnly = MediaSource(
            id = "ms2",
            supportsDirectPlay = false,
            supportsDirectStream = false,
            transcodingUrl = "/videos/200/master.m3u8?DeviceId=d1",
        )
        val r4 = PlaybackStreamResolver.resolve(
            baseUrl = "https://emby.example.com",
            itemId = "200",
            mediaSource = transcodeOnly,
            playSessionId = "ps2",
            token = "tok",
        )
        assertTrue(r4.isTranscoding)
        assertEquals(
            "https://emby.example.com/videos/200/master.m3u8?DeviceId=d1&api_key=tok",
            r4.url,
        )
    }

    @Test
    fun stallDetectorTriggersOncePerItemOnThreeStallsWithinMinuteAtOriginalQuality() {
        val detector = StallDetector()
        // Non-original quality never triggers
        assertFalse(detector.recordStall(1_000L, isOriginalQuality = false))
        assertFalse(detector.recordStall(2_000L, isOriginalQuality = false))
        assertFalse(detector.recordStall(3_000L, isOriginalQuality = false))

        // Stalls spread beyond 60s window do not trigger
        assertFalse(detector.recordStall(10_000L, isOriginalQuality = true))
        assertFalse(detector.recordStall(20_000L, isOriginalQuality = true))
        assertFalse(detector.recordStall(75_000L, isOriginalQuality = true)) // 10_000 evicted

        // 3rd stall within 60s triggers once
        assertTrue(detector.recordStall(76_000L, isOriginalQuality = true))
        // Further stalls on same item do NOT re-trigger
        assertFalse(detector.recordStall(77_000L, isOriginalQuality = true))

        // New item resets detector
        detector.resetForNewItem()
        assertFalse(detector.recordStall(80_000L, isOriginalQuality = true))
        assertFalse(detector.recordStall(81_000L, isOriginalQuality = true))
        assertTrue(detector.recordStall(82_000L, isOriginalQuality = true))
    }

    @Test
    fun introSkipAndAutoNextEpisodePoliciesWorkAsExpected() {
        val chapters = listOf(
            EmbyChapter(startPositionTicks = 0L, name = "Cold Open"),
            EmbyChapter(startPositionTicks = 30L * TimeTicks.TICKS_PER_SECOND, name = "OP", markerType = "IntroStart"),
            EmbyChapter(startPositionTicks = 120L * TimeTicks.TICKS_PER_SECOND, name = "Main", markerType = "IntroEnd"),
        )
        val range = IntroSkipDetector.findIntroRange(chapters)
        assertNotNull(range)
        assertEquals(30.0, range!!.startSec, 0.01)
        assertEquals(120.0, range.endSec, 0.01)
        assertFalse(IntroSkipDetector.shouldShowSkipButton(range, 29.0))
        assertTrue(IntroSkipDetector.shouldShowSkipButton(range, 45.0))
        assertFalse(IntroSkipDetector.shouldShowSkipButton(range, 120.0))

        // Auto next episode: last 10s
        assertFalse(AutoNextEpisodePolicy.shouldShowCountdown(true, false, 100.0, 120.0))
        assertTrue(AutoNextEpisodePolicy.shouldShowCountdown(true, false, 111.5, 120.0))
        assertEquals(9, AutoNextEpisodePolicy.remainingSeconds(111.5, 120.0))
        assertFalse(AutoNextEpisodePolicy.shouldShowCountdown(true, cancelledByUser = true, 115.0, 120.0))
        assertTrue(AutoNextEpisodePolicy.shouldAutoAdvanceOnEof(hasNextEpisode = true, cancelledByUser = false))
        assertFalse(AutoNextEpisodePolicy.shouldAutoAdvanceOnEof(hasNextEpisode = true, cancelledByUser = true))
    }
}

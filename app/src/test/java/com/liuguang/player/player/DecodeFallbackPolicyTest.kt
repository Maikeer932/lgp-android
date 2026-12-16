package com.liuguang.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecodeFallbackPolicyTest {
    @Test
    fun doesNotFallbackBeforeFirstFrameEvenIfHwdecNotReady() {
        val decision = DecodeFallbackPolicy.evaluateAfterFirstFrame(
            currentMode = DecodeMode.HW_EMBED,
            userManuallySelected = false,
            firstFrameRendered = false,
            hwdecCurrent = "no",
            itemId = "93715",
            lastFailedItemId = null,
        )
        assertFalse(decision.shouldFallback)
        assertFalse(decision.shouldPersist)
        assertNull(decision.reason)
    }

    @Test
    fun singleFailureSwitchesCurrentPlaybackOnlyWithoutPersisting() {
        val firstFail = DecodeFallbackPolicy.evaluateAfterFirstFrame(
            currentMode = DecodeMode.HW_EMBED,
            userManuallySelected = false,
            firstFrameRendered = true,
            hwdecCurrent = "no",
            itemId = "93715",
            lastFailedItemId = null,
        )
        assertTrue(firstFail.shouldFallback)
        assertFalse("1 failure must NOT persist", firstFail.shouldPersist)
        assertEquals(FallbackReason.NO_HWDEC_AFTER_FIRST_FRAME, firstFail.reason)
        assertEquals("93715", firstFail.nextLastFailedItemId)

        // Repeating failure on the SAME item still does not count as 2 distinct items
        val sameItemFail = DecodeFallbackPolicy.evaluateAfterFirstFrame(
            currentMode = DecodeMode.HW_EMBED,
            userManuallySelected = false,
            firstFrameRendered = true,
            hwdecCurrent = "",
            itemId = "93715",
            lastFailedItemId = firstFail.nextLastFailedItemId,
        )
        assertTrue(sameItemFail.shouldFallback)
        assertFalse("same item failing twice must NOT persist", sameItemFail.shouldPersist)
    }

    @Test
    fun twoConsecutiveDistinctItemFailuresPersistCompatMode() {
        val first = DecodeFallbackPolicy.evaluateOnVoError(
            currentMode = DecodeMode.HW_EMBED,
            userManuallySelected = false,
            itemId = "93715",
            lastFailedItemId = null,
        )
        assertTrue(first.shouldFallback)
        assertFalse(first.shouldPersist)
        assertEquals(FallbackReason.VO_INIT_FAILED, first.reason)

        val second = DecodeFallbackPolicy.evaluateOnVoError(
            currentMode = DecodeMode.HW_EMBED,
            userManuallySelected = false,
            itemId = "91616",
            lastFailedItemId = first.nextLastFailedItemId,
        )
        assertTrue(second.shouldFallback)
        assertTrue("2nd distinct consecutive failure must persist", second.shouldPersist)
        assertEquals(FallbackReason.VO_INIT_FAILED, second.reason)
    }

    @Test
    fun successfulHardwareFirstFrameResetsConsecutiveFailureMemory() {
        val ok = DecodeFallbackPolicy.evaluateAfterFirstFrame(
            currentMode = DecodeMode.HW_EMBED,
            userManuallySelected = false,
            firstFrameRendered = true,
            hwdecCurrent = "mediacodec",
            itemId = "91616",
            lastFailedItemId = "93715",
        )
        assertFalse(ok.shouldFallback)
        assertFalse(ok.shouldPersist)
        assertNull("successful hwdec must clear lastFailedItemId", ok.nextLastFailedItemId)
    }

    @Test
    fun manualSelectionAlwaysTakesPrecedence() {
        val afterFirst = DecodeFallbackPolicy.evaluateAfterFirstFrame(
            currentMode = DecodeMode.HW_EMBED,
            userManuallySelected = true,
            firstFrameRendered = true,
            hwdecCurrent = "no",
            itemId = "91616",
            lastFailedItemId = "93715",
        )
        assertFalse(afterFirst.shouldFallback)
        assertFalse(afterFirst.shouldPersist)

        val onVoErr = DecodeFallbackPolicy.evaluateOnVoError(
            currentMode = DecodeMode.HW_EMBED,
            userManuallySelected = true,
            itemId = "91616",
            lastFailedItemId = "93715",
        )
        assertFalse(onVoErr.shouldFallback)
        assertFalse(onVoErr.shouldPersist)
    }

    @Test
    fun detectsVoAndMediacodecEmbedErrorLogsOnlyAtErrorLevel() {
        assertTrue(DecodeFallbackPolicy.isVoInitErrorLog("vo/mediacodec_embed", 20, "init failed"))
        assertTrue(DecodeFallbackPolicy.isVoInitErrorLog("vo", 10, "fatal error"))
        assertTrue(DecodeFallbackPolicy.isVoInitErrorLog("cplayer", 20, "Error opening/initializing the selected video_out"))
        assertFalse("warn level (30) should not trigger", DecodeFallbackPolicy.isVoInitErrorLog("vo/mediacodec_embed", 30, "warning"))
        assertFalse("unrelated error should not trigger", DecodeFallbackPolicy.isVoInitErrorLog("ffmpeg", 20, "network timeout"))
    }

    @Test
    fun switchesToGpuForComplexSubtitlesOnlyWhenAutoHwEmbed() {
        assertTrue(DecodeFallbackPolicy.shouldSwitchToGpuForSubtitle(DecodeMode.HW_EMBED, false, "ass"))
        assertTrue(DecodeFallbackPolicy.shouldSwitchToGpuForSubtitle(DecodeMode.HW_EMBED, false, "hdmv_pgs_subtitle"))
        assertTrue(DecodeFallbackPolicy.shouldSwitchToGpuForSubtitle(DecodeMode.HW_EMBED, false, "ssa"))
        assertFalse("plain srt keeps hw_embed", DecodeFallbackPolicy.shouldSwitchToGpuForSubtitle(DecodeMode.HW_EMBED, false, "subrip"))
        assertFalse("manual hw_embed choice is respected", DecodeFallbackPolicy.shouldSwitchToGpuForSubtitle(DecodeMode.HW_EMBED, true, "ass"))
        assertFalse("already hw_copy does not re-trigger", DecodeFallbackPolicy.shouldSwitchToGpuForSubtitle(DecodeMode.HW_COPY, false, "ass"))
    }
}

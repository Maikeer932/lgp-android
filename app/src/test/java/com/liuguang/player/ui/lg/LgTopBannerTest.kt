package com.liuguang.player.ui.lg

import com.liuguang.player.ui.components.lg.LG_BANNER_DEFAULT_DURATION_MS
import com.liuguang.player.ui.components.lg.LgBannerState
import com.liuguang.player.ui.components.lg.LgBannerTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LgTopBannerTest {

    @Test
    fun autoDismissesAfterDefaultTwoSeconds() {
        var now = 1_000L
        val state = LgBannerState(clockMillis = { now })

        val msg = state.show("已切换线路", LgBannerTone.Success)
        assertEquals(LG_BANNER_DEFAULT_DURATION_MS, msg.durationMillis)
        assertEquals(2_000L, state.remainingAutoDismissMillis())

        now = 2_500L
        assertEquals(500L, state.remainingAutoDismissMillis())
        assertFalse(state.autoDismissIfExpired())
        assertNotNull(state.current)

        now = 3_000L
        assertEquals(0L, state.remainingAutoDismissMillis())
        assertTrue(state.autoDismissIfExpired())
        assertNull(state.current)
    }

    @Test
    fun replacingBannerResetsTimerAndIgnoresStaleDismissId() {
        var now = 5_000L
        val state = LgBannerState(clockMillis = { now })

        val first = state.show("第一条", durationMillis = 2_000L)
        now = 6_500L
        val second = state.show("第二条", durationMillis = 2_000L)

        // 旧消息的定时回调到达时不应关闭新消息
        state.dismiss(expectedId = first.id)
        assertEquals(second.id, state.current?.id)
        assertEquals(2_000L, state.remainingAutoDismissMillis())

        now = 8_000L
        assertEquals(500L, state.remainingAutoDismissMillis())
        assertFalse(state.autoDismissIfExpired())

        now = 8_500L
        assertTrue(state.autoDismissIfExpired())
        assertNull(state.current)
    }
}

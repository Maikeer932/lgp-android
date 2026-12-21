package com.liuguang.player.data

import org.junit.Assert.*
import org.junit.Test

class ServerActivityStoreTest {
    @Test fun historyPerServerAndAccountNotPerRoute() {
        val s = ServerProfile(id = "s", name = "Test", urls = listOf("https://a.example","https://b.example"), userId = "one")
        val key = ServerActivityStore.key(s)
        assertEquals(key, ServerActivityStore.key(s.copy(lockedUrlIndex = 1)))
        assertNotEquals(key, ServerActivityStore.key(s.copy(userId = "two")))
        assertNotEquals(key, ServerActivityStore.key(s.copy(id = "other")))
    }

    @Test fun unknownIsNotAnEmptyLibrary() {
        assertTrue(ServerActivityStore.format(0, -1).contains("影片数待同步"))
        assertTrue(ServerActivityStore.format(0, 0).contains("0 部影片"))
        val text = ServerActivityStore.format(System.currentTimeMillis(), 1234)
        assertTrue(text.contains("上次观看"))
        assertTrue(text.contains("1,234 部影片"))
        assertFalse(text.contains("线路"))
    }
}

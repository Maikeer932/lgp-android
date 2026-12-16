package com.liuguang.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbyAuthHeaderTest {
    @Test
    fun buildWithoutTokenOmitsTokenField() {
        val header = EmbyAuthHeader.build(
            device = "Pixel 8",
            deviceId = "dev-uuid-123",
            version = "0.1.0",
            token = null,
        )
        assertEquals(
            """MediaBrowser Client="LiuguangPlayer", Device="Pixel 8", DeviceId="dev-uuid-123", Version="0.1.0"""",
            header,
        )
        assertFalse(header.contains("Token="))
    }

    @Test
    fun buildWithTokenIncludesTokenField() {
        val header = EmbyAuthHeader.build(
            device = "Pixel 8",
            deviceId = "dev-uuid-123",
            version = "0.1.0",
            token = "tok_abc123",
        )
        assertEquals(
            """MediaBrowser Client="LiuguangPlayer", Device="Pixel 8", DeviceId="dev-uuid-123", Version="0.1.0", Token="tok_abc123"""",
            header,
        )
        assertTrue(header.contains("""Token="tok_abc123""""))
    }

    @Test
    fun buildSanitizesQuotesAndNewlines() {
        val header = EmbyAuthHeader.build(
            device = "Phone\"X\n",
            deviceId = "id-1",
            version = "0.1.0",
            token = "   ",
        )
        assertEquals(
            """MediaBrowser Client="LiuguangPlayer", Device="PhoneX", DeviceId="id-1", Version="0.1.0"""",
            header,
        )
    }
}

package com.liuguang.player.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.ZonedDateTime
import java.time.ZoneOffset
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ServerActivityStoreTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("server_activity", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun historyPerServerAndAccountNotPerRoute() {
        val s = ServerProfile(
            id = "s",
            name = "Test",
            urls = listOf("https://a.example", "https://b.example"),
            userId = "one",
            accessToken = "tok",
        )
        val key = ServerActivityStore.key(s)
        assertEquals(key, ServerActivityStore.key(s.copy(lockedUrlIndex = 1)))
        assertNotEquals(key, ServerActivityStore.key(s.copy(userId = "two")))
        assertNotEquals(key, ServerActivityStore.key(s.copy(id = "other")))
    }

    @Test
    fun relativeTimeBoundariesAndAcrossMidnight() {
        val baseNow = ZonedDateTime.of(2026, 12, 21, 0, 5, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()

        assertEquals(
            "刚刚 · 电影 12,846 部 · 剧集 2,391 部",
            ServerActivityStore.format(baseNow - 59_000L, 12_846, 2_391, baseNow),
        )
        assertEquals(
            "1分钟前 · 电影 12,846 部 · 剧集 2,391 部",
            ServerActivityStore.format(baseNow - 60_000L, 12_846, 2_391, baseNow),
        )
        assertEquals(
            "59分钟前 · 电影 12,846 部 · 剧集 2,391 部",
            ServerActivityStore.format(baseNow - (59L * 60_000L + 59_000L), 12_846, 2_391, baseNow),
        )
        assertEquals(
            "1小时前 · 电影 12,846 部 · 剧集 2,391 部",
            ServerActivityStore.format(baseNow - 3_600_000L, 12_846, 2_391, baseNow),
        )
        assertEquals(
            "23小时前 · 电影 12,846 部 · 剧集 2,391 部",
            ServerActivityStore.format(baseNow - (23L * 3_600_000L + 59L * 60_000L), 12_846, 2_391, baseNow),
        )
        assertEquals(
            "1天前 · 电影 12,846 部 · 剧集 2,391 部",
            ServerActivityStore.format(baseNow - 86_400_000L, 12_846, 2_391, baseNow),
        )
        assertEquals(
            "3天前 · 电影 12,846 部 · 剧集 2,391 部",
            ServerActivityStore.format(baseNow - 3L * 86_400_000L - 4_000_000L, 12_846, 2_391, baseNow),
        )

        // 跨午夜（23:55 -> 次日 00:05）仍按完整时长 10 分钟计算，不按日历天算
        val acrossMidnightWatch = ZonedDateTime.of(2026, 12, 20, 23, 55, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val text = ServerActivityStore.format(acrossMidnightWatch, 12_846, 2_391, baseNow)
        assertEquals("10分钟前 · 电影 12,846 部 · 剧集 2,391 部", text)
        assertFalse(text.contains("上次观看"))
        assertFalse(text.contains("部影片"))
    }

    @Test
    fun zeroCountsAndLegacyTotalCacheUpgrade() {
        val now = 1_790_000_000_000L
        assertEquals("暂无观看记录 · 影片数待同步", ServerActivityStore.format(0L, -1L, -1L, now))
        assertEquals("暂无观看记录 · 电影 0 部 · 剧集 0 部", ServerActivityStore.format(0L, 0L, 0L, now))

        val server = ServerProfile(
            id = "legacy",
            name = "Legacy",
            urls = listOf("https://legacy.example"),
            userId = "u1",
            accessToken = "tok",
        )
        val k = ServerActivityStore.key(server)
        context.getSharedPreferences("server_activity", Context.MODE_PRIVATE).edit()
            .putLong("$k.watch", now - 8L * 60_000L)
            .putLong("$k.count", 999L)
            .commit()

        // 旧合计不能拆分，首次取得分项前显示“影片数待同步”，并保留原观看时间
        assertEquals("8分钟前 · 影片数待同步", ServerActivityStore.subtitle(context, server, now))

        // 同步到分项后显示“电影 X 部 · 剧集 Y 部”并保持顺序
        ServerActivityStore.recordCounts(context, server, 12_846L, 2_391L)
        assertEquals(
            "8分钟前 · 电影 12,846 部 · 剧集 2,391 部",
            ServerActivityStore.subtitle(context, server, now),
        )
    }

    @Test
    fun missingFieldsPreserveExistingCountsAndAccountsAreIsolated() {
        val now = 1_790_000_000_000L
        val accountA = ServerProfile(
            id = "srv",
            name = "Srv",
            urls = listOf("https://a.example", "https://b.example"),
            userId = "alice",
            accessToken = "tok-a",
        )
        ServerActivityStore.watched(context, accountA, now - 480_000L)
        ServerActivityStore.recordCounts(context, accountA, 12_846L, 2_391L)

        // 缺字段或非法响应不覆盖已有有效分项
        assertNull(ServerActivityStore.parseCounts(JSONObject("""{"MovieCount": 10}""")))
        assertNull(ServerActivityStore.parseCounts(JSONObject("""{"SeriesCount": 5}""")))
        assertNull(ServerActivityStore.parseCounts(JSONObject("""{"MovieCount": -1, "SeriesCount": 5}""")))
        assertNull(ServerActivityStore.parseCounts(null))
        ServerActivityStore.recordCounts(context, accountA, -1L, 5L)

        // 切线路共享同一账号数据
        val switchedRoute = accountA.copy(lockedUrlIndex = 1, activeUrlIndex = 1)
        val subtitleA = ServerActivityStore.subtitle(context, switchedRoute, now)
        assertEquals("8分钟前 · 电影 12,846 部 · 剧集 2,391 部", subtitleA)
        assertFalse(subtitleA.contains("上次观看"))

        // 换账号后必须为空状态，完整验证账号隔离
        val accountB = accountA.copy(userId = "bob")
        assertEquals("暂无观看记录 · 影片数待同步", ServerActivityStore.subtitle(context, accountB, now))
    }
}

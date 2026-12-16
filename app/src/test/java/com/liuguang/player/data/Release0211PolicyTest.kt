package com.liuguang.player.data

import com.liuguang.player.ui.search.SearchQueryPolicy
import com.liuguang.player.ui.settings.buildSettingsGroups
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.2.1.1 核心策略单测：
 * - 服务器显示名取 ServerName/备注名，绝不误用用户名；
 * - 画质上限已取消，一律返回 ORIGINAL；
 * - 横竖版卡片判定（全横/全竖/混合）；
 * - 收藏乐观更新与失败回滚；
 * - 搜索防抖同词去重与最近搜索上限；
 * - 设置页每行均有真实点击回调且不包含“默认画质”。
 */
class Release0211PolicyTest {

    @Test
    fun serverDisplayNamePrefersRemarkThenServerNameNeverUsername() {
        val noRemark = ServerProfile(
            id = "s1",
            name = "",
            serverName = "家庭影音服",
            urls = listOf("https://nas.example.com"),
            username = "alice_user",
        )
        assertEquals("家庭影音服", noRemark.displayName)

        val withRemark = noRemark.copy(name = "客厅 Emby")
        assertEquals("客厅 Emby", withRemark.displayName)

        val accidentalUserAsName = noRemark.copy(name = "alice_user")
        assertEquals("家庭影音服", accidentalUserAsName.displayName)

        val gallery = ServerProfile(
            id = ServerProfile.GALLERY_SERVER_ID,
            name = "",
            serverName = "",
            urls = listOf(ServerProfile.GALLERY_BASE_URL),
            username = "member01",
        )
        assertEquals("流光画廊", gallery.displayName)

        // Gallery stays ORIGINAL; third-party servers support per-server bitrate limit for weak-network transcoding fallback
        assertEquals(QualityLimitOption.ORIGINAL, gallery.copy(maxBitrateMbps = 6).qualityLimit)
        assertEquals(QualityLimitOption.MBPS_6, noRemark.copy(maxBitrateMbps = 6).qualityLimit)
    }

    @Test
    fun aspectRatioPolicyDetectsLandscapeVsPortrait() {
        assertTrue(CardLayoutPolicy.shouldUseLandscapeRatios(listOf(1.77, 1.5, 1.6)))
        assertFalse(CardLayoutPolicy.shouldUseLandscapeRatios(listOf(0.67, 0.72, 0.68)))
        assertTrue(CardLayoutPolicy.shouldUseLandscapeRatios(listOf(1.5, 1.6, 0.67)))
        assertFalse(CardLayoutPolicy.shouldUseLandscapeRatios(listOf(1.5, 0.67, 0.68)))
        assertFalse(CardLayoutPolicy.shouldUseLandscapeRatios(listOf(null, null)))
        assertFalse(CardLayoutPolicy.shouldUseLandscapeRatios(emptyList()))
    }

    @Test
    fun favoriteOptimisticToggleUpdatesImmediatelyAndRollsBackOnError() = runBlocking {
        var localState = false
        val okResult = FavoriteTogglePolicy.toggleOptimistically(
            currentFavorite = localState,
            applyLocal = { localState = it },
            remoteCall = { /* success */ },
            onError = { throw AssertionError("Should not fail") },
        )
        assertTrue(okResult)
        assertTrue(localState)

        var errorCalled = false
        val failResult = FavoriteTogglePolicy.toggleOptimistically(
            currentFavorite = localState,
            applyLocal = { localState = it },
            remoteCall = { throw RuntimeException("network error") },
            onError = { errorCalled = true },
        )
        assertTrue(errorCalled)
        assertTrue("Must roll back to true on failure", failResult)
        assertTrue("Local UI state must roll back to true", localState)
    }

    @Test
    fun searchPolicyDeduplicatesSameQueryAndCapsRecentHistory() {
        assertFalse(SearchQueryPolicy.shouldExecute("   ", null))
        assertTrue(SearchQueryPolicy.shouldExecute("海边", null))
        assertFalse(SearchQueryPolicy.shouldExecute(" 海边 ", "海边"))
        assertTrue(SearchQueryPolicy.shouldExecute("海边来信", "海边"))

        var recent = emptyList<String>()
        for (i in 1..15) {
            recent = SearchQueryPolicy.recordRecent(recent, "词$i")
        }
        assertEquals(10, recent.size)
        assertEquals("词15", recent.first())
        // Re-searching moves existing item to front without duplicate
        recent = SearchQueryPolicy.recordRecent(recent, "词8")
        assertEquals(10, recent.size)
        assertEquals("词8", recent.first())
    }

    @Test
    fun everySettingsRowHasClickableTargetAndNoQualityRowExists() {
        val clicked = mutableListOf<String>()
        val groups = buildSettingsGroups(
            decodeModeText = "硬解+",
            subtitlePrefText = "优先中文",
            longPressSpeedText = "2.0×",
            doubleTapSeekText = "10 秒",
            playerMaxCacheText = "已禁用",
            serverCountText = "2 台",
            serverOnline = true,
            routeSummaryText = "自动 · 86 ms",
            cacheSummaryText = "12 MB",
            updateSummaryText = "已是最新",
            onClickDecode = { clicked += "decode" },
            onClickSubtitle = { clicked += "subtitle" },
            onClickSpeed = { clicked += "speed" },
            onClickDoubleTapSeek = { clicked += "double_tap_seek" },
            onClickPlayerMaxCache = { clicked += "player_max_cache" },
            onClickServers = { clicked += "servers" },
            onClickRoute = { clicked += "route" },
            onClickCache = { clicked += "cache" },
            onClickUpdate = { clicked += "update" },
            onClickDiagnostics = { clicked += "diagnostics" },
        )
        val allRows = groups.flatMap { it.second }
        assertFalse(allRows.any { it.title.contains("画质") })
        allRows.forEach { it.onClick() }
        assertEquals(allRows.size, clicked.distinct().size)
        assertEquals(10, clicked.size)
    }
}

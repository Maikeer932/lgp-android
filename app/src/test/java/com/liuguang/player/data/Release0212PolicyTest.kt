package com.liuguang.player.data

import com.liuguang.player.ui.detail.DetailCodeExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.2.1.2 核心策略单测：
 * - 番号提取（正常番号 / URL 过滤 / 无番号）；
 * - /me 结果 -> 画廊线路列表（含白线 / 仅主线路）及 isGallery 判定；
 * - line2_not_whitelisted 403 自动回退主线路；
 * - 海报墙缓存读写与 24 条上限。
 */
class Release0212PolicyTest {

    @Test
    fun detailCodeExtractorMatchesStrictCodesAndRejectsUrls() {
        assertEquals(
            "SSIS-888",
            DetailCodeExtractor.extractFrom("SSIS-888 海边来信", emptyMap()),
        )
        assertEquals(
            "ABW-012A",
            DetailCodeExtractor.extractFrom("示例影片", mapOf("JavId" to "abw-012a")),
        )
        // Must NEVER treat URLs in ProviderIds as code!
        assertNull(
            DetailCodeExtractor.extractFrom(
                "普通电影标题",
                mapOf("JavDb" to "https://javdb.com/v/p3gd95", "Link" to "http://example.com/a/b"),
            ),
        )
        assertNull(
            DetailCodeExtractor.extractFrom("没有番号的剧情片", emptyMap()),
        )
    }

    @Test
    fun galleryLine2EntitlementAndFallbackPolicy() {
        assertTrue(ServerProfile.isGalleryUrl(ServerProfile.GALLERY_BASE_URL))
        assertTrue(ServerProfile.isGalleryUrl(ServerProfile.GALLERY_LINE2_URL))
        assertFalse(ServerProfile.isGalleryUrl("https://other.example.com"))

        val baseGallery = ServerProfile(
            id = ServerProfile.GALLERY_SERVER_ID,
            name = "",
            serverName = "流光画廊",
            urls = listOf(ServerProfile.GALLERY_BASE_URL),
            username = "vip",
        )

        val withLine2 = GalleryRoutePolicy.applyLine2Entitlement(baseGallery, hasLine2 = true)
        assertEquals(listOf(ServerProfile.GALLERY_BASE_URL, ServerProfile.GALLERY_LINE2_URL), withLine2.urls)
        assertEquals(if (ServerProfile.DEFAULT_PREFER_LINE2) 1 else 0, withLine2.activeUrlIndex)

        val mainOnly = GalleryRoutePolicy.applyLine2Entitlement(withLine2, hasLine2 = false)
        assertEquals(listOf(ServerProfile.GALLERY_BASE_URL), mainOnly.urls)
        assertEquals(0, mainOnly.activeUrlIndex)

        // 403 line2_not_whitelisted triggers fallback to main line
        assertTrue(GalleryRoutePolicy.isLine2NotWhitelistedError(403, """{"error":"line2_not_whitelisted"}"""))
        assertFalse(GalleryRoutePolicy.isLine2NotWhitelistedError(401, "line2_not_whitelisted"))
        assertFalse(GalleryRoutePolicy.isLine2NotWhitelistedError(403, "other_error"))

        val onLine2 = withLine2.copy(activeUrlIndex = 1, lockedUrlIndex = 1)
        val fallenBack = GalleryRoutePolicy.fallbackToMainLine(onLine2)
        assertEquals(listOf(ServerProfile.GALLERY_BASE_URL), fallenBack.urls)
        assertEquals(0, fallenBack.activeUrlIndex)
        assertNull(fallenBack.lockedUrlIndex)
    }

    @Test
    fun posterWallCacheReadsWritesDedupsAndCapsAt24() {
        var backing = ""
        val cache = PosterWallCache(loadRaw = { backing }, saveRaw = { backing = it })
        assertTrue(cache.loadUrls().isEmpty())

        val input = (1..30).map { "https://jf.dqx99999.shop/Items/id$it/Images/Primary?maxWidth=200&tag=t$it" } +
            listOf("not-a-url", "https://jf.dqx99999.shop/Items/id1/Images/Primary?maxWidth=200&tag=t1")
        cache.saveUrls(input)

        val loaded = cache.loadUrls()
        assertEquals(24, loaded.size)
        assertEquals("https://jf.dqx99999.shop/Items/id1/Images/Primary?maxWidth=200&tag=t1", loaded.first())
    }
}

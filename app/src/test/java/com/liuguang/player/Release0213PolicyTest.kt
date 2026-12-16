package com.liuguang.player

import com.liuguang.player.data.CategoryListMode
import com.liuguang.player.data.CategoryQueryBuilder
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.data.LibraryCoverCacheStore
import com.liuguang.player.data.LibraryCoverFallbackController
import com.liuguang.player.data.LibraryCoverPolicy
import com.liuguang.player.ui.detail.DetailOverviewSanitizer
import com.liuguang.player.ui.detail.DetailSection
import com.liuguang.player.ui.detail.DetailSectionOrderPolicy
import com.liuguang.player.ui.detail.DetailStillsPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.2.1.3 核心策略单测：
 * - 媒体库封面兜底（有封面不请求、无封面只请求一次并缓存 1 天、Thumb > Backdrop > Primary）；
 * - 简介截断（含/不含“发行日期：”、截完为空）；
 * - 详情页严格区块顺序与“没有就不显示”；
 * - 标签/片商/导演查询参数；
 * - 剧照切片（20 张取 7 张、3 张取 2 张、1 张取 0 张）与按 index 生成地址。
 */
class Release0213PolicyTest {

    private class FakeCoverCacheStore : LibraryCoverCacheStore {
        private val map = HashMap<String, Pair<String, Long>>()

        override fun get(serverId: String, libraryId: String, nowMs: Long): String? {
            val entry = map["$serverId:$libraryId"] ?: return null
            return if (nowMs - entry.second <= LibraryCoverPolicy.CACHE_TTL_MS) entry.first else null
        }

        override fun put(serverId: String, libraryId: String, url: String, nowMs: Long) {
            map["$serverId:$libraryId"] = url to nowMs
        }
    }

    @Test
    fun libraryCoverFallback_serverHasCover_neverRequests() = runBlocking {
        val store = FakeCoverCacheStore()
        val controller = LibraryCoverFallbackController(store)
        val view = EmbyItem(id = "lib1", name = "流光剧情", imageTags = mapOf("Primary" to "tagA"))

        assertFalse(controller.needsNetworkFetch("srv", view))
        var called = 0
        val res = controller.fetchIfNeeded("srv", view) {
            called++
            "https://example/should-not-happen.jpg"
        }
        assertNull(res)
        assertEquals(0, called)
    }

    @Test
    fun libraryCoverFallback_noServerCover_fetchesOnceAndCachesForOneDay() = runBlocking {
        var now = 1_000_000L
        val store = FakeCoverCacheStore()
        val controller = LibraryCoverFallbackController(store, nowProvider = { now })
        val view = EmbyItem(id = "90145", name = "流光欧美", imageTags = emptyMap())

        assertTrue(controller.needsNetworkFetch("gallery", view))
        var called = 0
        val first = controller.fetchIfNeeded("gallery", view) {
            called++
            "https://jf.dqx99999.shop/Items/m1/Images/Thumb?maxWidth=480"
        }
        assertEquals("https://jf.dqx99999.shop/Items/m1/Images/Thumb?maxWidth=480", first)
        assertEquals(1, called)
        assertFalse(controller.needsNetworkFetch("gallery", view))

        // 同会话再次调用不发网络请求，直接返回缓存
        val second = controller.fetchIfNeeded("gallery", view) {
            called++
            "https://jf.dqx99999.shop/Items/m2/Images/Thumb"
        }
        assertEquals(first, second)
        assertEquals(1, called)

        // 新建 controller（模拟冷启动重进），在 1 天内直接命中本机缓存，不发请求
        val controller2 = LibraryCoverFallbackController(store, nowProvider = { now + 12L * 3600_000L })
        assertFalse(controller2.needsNetworkFetch("gallery", view))
        assertEquals(first, controller2.resolveCachedOrServerCover("gallery", view) { null })

        // 超过 1 天后缓存失效，重新允许拉取
        val controller3 = LibraryCoverFallbackController(store, nowProvider = { now + LibraryCoverPolicy.CACHE_TTL_MS + 1000L })
        assertTrue(controller3.needsNetworkFetch("gallery", view))
    }

    @Test
    fun libraryCoverFallback_priorityThumbThenBackdropThenPrimary() {
        val item = EmbyItem(id = "m1", name = "Test")
        assertEquals(
            "thumb",
            LibraryCoverPolicy.pickFallbackCoverUrl(item, { "thumb" }, { "backdrop" }, { "primary" }),
        )
        assertEquals(
            "backdrop",
            LibraryCoverPolicy.pickFallbackCoverUrl(item, { null }, { "backdrop" }, { "primary" }),
        )
        assertEquals(
            "primary",
            LibraryCoverPolicy.pickFallbackCoverUrl(item, { null }, { "" }, { "primary" }),
        )

        val params = LibraryCoverPolicy.buildFallbackCoverQueryParams("90145")
        assertEquals("90145", params["ParentId"])
        assertEquals("true", params["Recursive"])
        assertEquals("Movie,Series", params["IncludeItemTypes"])
        assertEquals("DateCreated", params["SortBy"])
        assertEquals("Descending", params["SortOrder"])
        assertEquals("1", params["Limit"])
        assertEquals("Thumb,Backdrop,Primary", params["EnableImageTypes"])
        assertEquals("1", params["ImageTypeLimit"])
    }

    @Test
    fun overviewSanitizer_cutsScrapedMetadataAndDropsEmpty() {
        val mixed = "海边小镇的一封旧信牵出跨越十年的约定。发行日期：2024-06-15。片商：流光影业。导演：张三。评分：4.8。类型：剧情。"
        assertEquals("海边小镇的一封旧信牵出跨越十年的约定。", DetailOverviewSanitizer.clean(mixed))

        val plain = "这是一段纯粹的剧情简介，没有拼接元数据。"
        assertEquals(plain, DetailOverviewSanitizer.clean(plain))

        val onlyMeta = "发行日期：2022-05-26。片商：SOD Create。导演：五右衛門。"
        assertEquals("", DetailOverviewSanitizer.clean(onlyMeta))

        val halfColon = "剧情正文 發行日期:2023-01-01"
        assertEquals("剧情正文", DetailOverviewSanitizer.clean(halfColon))

        assertEquals("", DetailOverviewSanitizer.clean(null))
        assertEquals("", DetailOverviewSanitizer.clean("   "))
    }

    @Test
    fun detailSectionOrder_strictOrderAndHidesMissingBlocks() {
        val all = DetailSectionOrderPolicy.visibleSections(
            hasTags = true,
            canPlay = true,
            hasOverviewOrSkeleton = true,
            hasCast = true,
            hasStills = true,
            hasSimilar = true,
            hasCredits = true,
            hasMediaInfo = true,
        )
        assertEquals(
            listOf(
                DetailSection.HERO,
                DetailSection.HEADER,
                DetailSection.TAGS,
                DetailSection.ACTIONS,
                DetailSection.OVERVIEW,
                DetailSection.CAST,
                DetailSection.STILLS,
                DetailSection.SIMILAR,
                DetailSection.CREDITS,
                DetailSection.MEDIA_INFO,
            ),
            all,
        )

        val minimal = DetailSectionOrderPolicy.visibleSections(
            hasTags = false,
            canPlay = true,
            hasOverviewOrSkeleton = false,
            hasCast = false,
            hasStills = false,
            hasSimilar = false,
            hasCredits = false,
            hasMediaInfo = false,
        )
        assertEquals(
            listOf(DetailSection.HERO, DetailSection.HEADER, DetailSection.ACTIONS),
            minimal,
        )
    }

    @Test
    fun tagStudioDirectorQueryParams_matchEmbySpec() {
        val genreParams = CategoryQueryBuilder.buildQueryParams(
            parentId = "剧情",
            listMode = CategoryListMode.GENRE,
            startIndex = 0,
            limit = 50,
        )
        assertNull(genreParams["ParentId"])
        assertEquals("true", genreParams["Recursive"])
        assertEquals("Movie", genreParams["IncludeItemTypes"])
        assertEquals("剧情", genreParams["Genres"])
        assertEquals("DateCreated", genreParams["SortBy"])
        assertEquals("Descending", genreParams["SortOrder"])

        val studioParams = CategoryQueryBuilder.buildQueryParams(
            parentId = "プレミアム",
            listMode = CategoryListMode.STUDIO,
            startIndex = 50,
            limit = 50,
        )
        assertNull(studioParams["ParentId"])
        assertEquals("プレミアム", studioParams["Studios"])
        assertEquals("false", studioParams["EnableTotalRecordCount"])

        val personParams = CategoryQueryBuilder.buildQueryParams(
            parentId = "dir_1001",
            listMode = CategoryListMode.PERSON_MOVIES,
            startIndex = 0,
            limit = 50,
        )
        assertNull(personParams["ParentId"])
        assertEquals("dir_1001", personParams["PersonIds"])
        assertEquals("Movie,Series", personParams["IncludeItemTypes"])
    }

    @Test
    fun stillsPolicy_capsAtSevenAndSkipsIndexZero() {
        val twentyTags = (0 until 20).map { "tag_$it" }
        val fromTwenty = DetailStillsPolicy.extractStillEntries(twentyTags)
        assertEquals(7, fromTwenty.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), fromTwenty.map { it.index })
        assertEquals("tag_1", fromTwenty.first().tag)
        assertEquals("tag_7", fromTwenty.last().tag)

        val threeTags = listOf("t0", "t1", "t2")
        val fromThree = DetailStillsPolicy.extractStillEntries(threeTags)
        assertEquals(2, fromThree.size)
        assertEquals(listOf(1, 2), fromThree.map { it.index })

        assertTrue(DetailStillsPolicy.extractStillEntries(listOf("only_hero")).isEmpty())
        assertTrue(DetailStillsPolicy.extractStillEntries(emptyList()).isEmpty())

        assertEquals(
            "https://jf.dqx99999.shop/Items/abc/Images/Backdrop/3?maxWidth=480&quality=80&tag=t3",
            DetailStillsPolicy.buildStillThumbUrl("https://jf.dqx99999.shop/", "abc", 3, "t3"),
        )
        assertEquals(
            "https://jf.dqx99999.shop/Items/abc/Images/Backdrop/3?maxWidth=1920&quality=90&tag=t3",
            DetailStillsPolicy.buildStillFullUrl("https://jf.dqx99999.shop", "abc", 3, "t3"),
        )
    }
}

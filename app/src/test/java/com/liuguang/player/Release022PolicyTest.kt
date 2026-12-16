package com.liuguang.player

import com.liuguang.player.data.EmbyPerson
import com.liuguang.player.ui.detail.DetailActionId
import com.liuguang.player.ui.detail.DetailActionRowPolicy
import com.liuguang.player.ui.detail.DetailCastPolicy
import com.liuguang.player.ui.detail.DetailHeroInfoLineFormatter
import com.liuguang.player.ui.detail.DetailInfoTablePolicy
import com.liuguang.player.ui.detail.DetailPersonLinkUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LGplayer 0.2.2 详情页新策略单元测试：
 * 1) 影片资料表缺字段自动省略、原名与片名相同时不显示；
 * 2) 演职人员中导演永远排第一位并标注「导演」；
 * 3) 操作行数量（流光 4 项 / 非流光 3 项 / 剧集追加下一集）；
 * 4) 首屏信息行格式（日期 · 类型前 2 个用 / 连接 · 时长）。
 */
class Release022PolicyTest {

    @Test
    fun infoTable_omitsMissingFieldsAndHidesDuplicateOriginalTitle() {
        val model = DetailInfoTablePolicy.build(
            releaseDate = "2024-06-15",
            duration = null,
            code = "SSIS-888",
            rating = "8.8",
            resolution = null,
            codec = "HEVC",
            audio = null,
            subtitle = null,
            container = "MKV",
            bitrate = null,
            genres = listOf("剧情", "恋爱"),
            studios = emptyList(),
            directors = listOf(DetailPersonLinkUi("d1", "キョウセイ")),
            originalTitle = "海边来信",
            displayTitle = "海边来信",
            rawTitle = "SSIS-888 海边来信",
        )
        assertFalse(model.isEmpty)
        val allLabels = model.gridRows.flatMap { listOfNotNull(it.first.label, it.second?.label) }
        assertEquals(listOf("发行日期", "番号", "评分", "编码", "文件"), allLabels)
        assertEquals(3, model.gridRows.size)
        assertNull(model.gridRows[2].second)
        assertNull(model.originalTitle)
    }

    @Test
    fun infoTable_keepsDistinctOriginalTitleAndReportsEmptyWhenAllBlank() {
        val withOriginal = DetailInfoTablePolicy.build(
            originalTitle = "海辺からの手紙",
            displayTitle = "海边来信",
            rawTitle = "SSIS-888 海边来信",
        )
        assertFalse(withOriginal.isEmpty)
        assertEquals("海辺からの手紙", withOriginal.originalTitle)

        val empty = DetailInfoTablePolicy.build()
        assertTrue(empty.isEmpty)
    }

    @Test
    fun castPolicy_placesDirectorFirstBeforeActors() {
        val people = listOf(
            EmbyPerson(id = "a1", name = "演员甲", type = "Actor"),
            EmbyPerson(id = "d1", name = "导演乙", type = "Director"),
            EmbyPerson(id = "a2", name = "演员丙", type = "Actor"),
            EmbyPerson(id = "d1", name = "导演乙", type = "Actor"), // 同一人兼任去重
        )
        val ordered = DetailCastPolicy.buildOrderedCast(people)
        assertEquals(3, ordered.size)
        assertEquals("导演乙", ordered[0].name)
        assertEquals("导演", ordered[0].roleLabel)
        assertTrue(ordered[0].isDirector)
        assertEquals("演员甲", ordered[1].name)
        assertEquals("演员", ordered[1].roleLabel)
        assertFalse(ordered[1].isDirector)
        assertEquals("演员丙", ordered[2].name)
    }

    @Test
    fun actionRowPolicy_countsForGalleryNonGalleryAndEpisode() {
        val galleryMovie = DetailActionRowPolicy.resolveActions(showWatchTogether = true, hasNextEpisode = false)
        assertEquals(
            listOf(DetailActionId.WATCH_TOGETHER, DetailActionId.FAVORITE, DetailActionId.PLAYED),
            galleryMovie,
        )

        val otherServerMovie = DetailActionRowPolicy.resolveActions(showWatchTogether = false, hasNextEpisode = false)
        assertEquals(
            listOf(DetailActionId.FAVORITE, DetailActionId.PLAYED),
            otherServerMovie,
        )

        val otherServerEpisode = DetailActionRowPolicy.resolveActions(showWatchTogether = false, hasNextEpisode = true)
        assertEquals(
            listOf(DetailActionId.FAVORITE, DetailActionId.PLAYED, DetailActionId.NEXT_EPISODE),
            otherServerEpisode,
        )
    }

    @Test
    fun heroInfoLine_formatsDateTopTwoGenresAndDuration() {
        assertEquals(
            "2024-06-15 · 剧情 / 恋爱 · 1 小时 52 分钟",
            DetailHeroInfoLineFormatter.format(
                date = "2024-06-15",
                genres = listOf("剧情", "恋爱", "单体作品"),
                duration = "1 小时 52 分钟",
            ),
        )
        assertEquals(
            "2024 · 48 分钟",
            DetailHeroInfoLineFormatter.format(
                date = "2024",
                genres = emptyList(),
                duration = "48 分钟",
            ),
        )
    }
}

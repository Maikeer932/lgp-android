package com.liuguang.player.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SeriesEpisodePickerPolicyTest {

    @Test
    fun resolvePrimaryActionHandlesInProgressUnwatchedAndAllWatched() {
        val ep1 = EmbyItem(id = "e1", name = "第一集", type = "Episode", parentIndexNumber = 1, indexNumber = 1)
        val ep2 = EmbyItem(
            id = "e2",
            name = "第二集",
            type = "Episode",
            parentIndexNumber = 1,
            indexNumber = 2,
            userData = UserData(playbackPositionTicks = 120L * TimeTicks.TICKS_PER_SECOND, played = false),
        )
        val ep3 = EmbyItem(id = "e3", name = "第三集", type = "Episode", parentIndexNumber = 1, indexNumber = 3)

        // 有正在看的第 2 集 -> 继续播放 第 2 集
        val inProgress = SeriesEpisodePickerPolicy.resolvePrimaryAction(listOf(ep3, ep1, ep2))
        assertNotNull(inProgress)
        assertEquals("e2", inProgress!!.episode.id)
        assertEquals(SeriesPlayActionKind.CONTINUE, inProgress.kind)
        assertEquals("继续播放 第 2 集", inProgress.label)

        // 都没看过 -> 播放 第 1 集
        val unwatched = SeriesEpisodePickerPolicy.resolvePrimaryAction(listOf(ep1, ep3))
        assertNotNull(unwatched)
        assertEquals("e1", unwatched!!.episode.id)
        assertEquals(SeriesPlayActionKind.PLAY_FIRST, unwatched.kind)
        assertEquals("播放 第 1 集", unwatched.label)

        // 全看完 -> 重新播放 第 1 集
        val allPlayed = listOf(
            ep1.copy(userData = UserData(played = true)),
            ep3.copy(userData = UserData(played = true)),
        )
        val replay = SeriesEpisodePickerPolicy.resolvePrimaryAction(allPlayed)
        assertNotNull(replay)
        assertEquals("e1", replay!!.episode.id)
        assertEquals(SeriesPlayActionKind.REPLAY_FIRST, replay.kind)
        assertEquals("重新播放 第 1 集", replay.label)
    }

    @Test
    fun buildPageRangesSegmentsOnlyOverThirtyEpisodes() {
        assertTrue(SeriesEpisodePickerPolicy.buildPageRanges(12).isEmpty())
        assertTrue(SeriesEpisodePickerPolicy.buildPageRanges(30).isEmpty())

        val ranges = SeriesEpisodePickerPolicy.buildPageRanges(65)
        assertEquals(3, ranges.size)
        assertEquals(EpisodePageRange("1-30", 0, 30), ranges[0])
        assertEquals(EpisodePageRange("31-60", 30, 60), ranges[1])
        assertEquals(EpisodePageRange("61-65", 60, 65), ranges[2])
    }

    @Test
    fun loadEpisodesUsingCacheSkipsNetworkWhenCached() = runBlocking {
        val cache = SeriesEpisodesMemoryCache(maxEntries = 10)
        val networkCalls = AtomicInteger(0)
        val cachedEps = listOf(
            EmbyItem(id = "e1", name = "E1", type = "Episode", parentIndexNumber = 1, indexNumber = 1),
            EmbyItem(id = "e2", name = "E2", type = "Episode", parentIndexNumber = 1, indexNumber = 2),
        )
        cache.put("series-1", cachedEps, serverId = "srv-a")

        val fromCache = SeriesEpisodePickerPolicy.loadEpisodesUsingCache(
            seriesId = "series-1",
            serverId = "srv-a",
            cache = cache,
            fetcher = {
                networkCalls.incrementAndGet()
                emptyList()
            },
        )
        assertEquals(0, networkCalls.get())
        assertEquals(listOf("e1", "e2"), fromCache.map { it.id })

        // 不同服务器未命中缓存时才发 1 次请求并写入缓存
        val fetched = SeriesEpisodePickerPolicy.loadEpisodesUsingCache(
            seriesId = "series-1",
            serverId = "srv-b",
            cache = cache,
            fetcher = {
                networkCalls.incrementAndGet()
                listOf(EmbyItem(id = "b1", name = "B1", type = "Episode", parentIndexNumber = 1, indexNumber = 1))
            },
        )
        assertEquals(1, networkCalls.get())
        assertEquals(listOf("b1"), fetched.map { it.id })
        assertEquals(1, cache.get("series-1", "srv-b")?.size)
    }
}

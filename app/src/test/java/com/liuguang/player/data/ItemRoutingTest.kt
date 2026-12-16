package com.liuguang.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemRoutingTest {

    @Test
    fun itemNavigatorRoutesEveryTypeCorrectly() {
        assertEquals(
            ItemDestination.Detail("m1"),
            ItemNavigator.route(EmbyItem(id = "m1", name = "M", type = "Movie")),
        )
        assertEquals(
            ItemDestination.Detail("e1"),
            ItemNavigator.route(EmbyItem(id = "e1", name = "E", type = "Episode")),
        )
        assertEquals(
            ItemDestination.Detail("v1"),
            ItemNavigator.route(EmbyItem(id = "v1", name = "V", type = "Video")),
        )
        assertEquals(
            ItemDestination.ListView("b1", "合集A", CategoryListMode.BOXSET_CHILDREN),
            ItemNavigator.route(EmbyItem(id = "b1", name = "合集A", type = "BoxSet", isFolder = true)),
        )
        assertEquals(
            ItemDestination.Series("s1", "番剧A"),
            ItemNavigator.route(EmbyItem(id = "s1", name = "番剧A", type = "Series", isFolder = true)),
        )
        assertEquals(
            ItemDestination.Series("s1", "番剧A"),
            ItemNavigator.route(
                EmbyItem(id = "sea1", name = "Season 1", type = "Season", seriesId = "s1", seriesName = "番剧A", isFolder = true)
            ),
        )
        assertEquals(
            ItemDestination.ListView("f1", "文件夹", CategoryListMode.FOLDER),
            ItemNavigator.route(EmbyItem(id = "f1", name = "文件夹", type = "Folder", isFolder = true)),
        )
    }

    @Test
    fun categoryQueryParamsMatchCollectionTypes() {
        val movies = CategoryQueryBuilder.buildQueryParams("10", CategoryListMode.MOVIES, 0, 50)
        assertEquals("10", movies["ParentId"])
        assertEquals("true", movies["Recursive"])
        assertEquals("Movie", movies["IncludeItemTypes"])
        assertEquals("DateCreated", movies["SortBy"])
        assertEquals("Descending", movies["SortOrder"])

        val boxsets = CategoryQueryBuilder.buildQueryParams("9799", CategoryListMode.BOXSETS, 0, 50)
        assertEquals("9799", boxsets["ParentId"])
        assertFalse(boxsets.containsKey("Recursive"))
        assertFalse(boxsets.containsKey("IncludeItemTypes"))
        assertFalse(boxsets.containsKey("SortBy"))

        val tvshows = CategoryQueryBuilder.buildQueryParams("43963", CategoryListMode.TVSHOWS, 0, 50)
        assertEquals("43963", tvshows["ParentId"])
        assertEquals("true", tvshows["Recursive"])
        assertEquals("Series", tvshows["IncludeItemTypes"])
        assertEquals("DateCreated", tvshows["SortBy"])
        assertEquals("Descending", tvshows["SortOrder"])

        val boxsetChildren = CategoryQueryBuilder.buildQueryParams("1001", CategoryListMode.BOXSET_CHILDREN, 50, 50)
        assertEquals("true", boxsetChildren["Recursive"])
        assertEquals("Movie,Episode,Video", boxsetChildren["IncludeItemTypes"])
        assertEquals("50", boxsetChildren["StartIndex"])
    }

    @Test
    fun tvShowsHomeMergerDeduplicatesAndPreservesOrder() {
        val mixed = listOf(
            EmbyItem(id = "ep1", name = "Ep1", type = "Episode", seriesId = "s1", seriesName = "番剧1", seriesPrimaryImageTag = "tag1"),
            EmbyItem(id = "sea2", name = "S1", type = "Season", seriesId = "s2", seriesName = "番剧2", seriesPrimaryImageTag = "tag2"),
            EmbyItem(id = "ep2", name = "Ep2", type = "Episode", seriesId = "s1", seriesName = "番剧1", seriesPrimaryImageTag = "tag1"),
            EmbyItem(id = "s3", name = "番剧3", type = "Series", imageTags = mapOf("Primary" to "tag3")),
            EmbyItem(id = "s2", name = "番剧2正式", type = "Series", imageTags = mapOf("Primary" to "tag2real")),
        )
        val merged = TvShowsHomeMerger.mergeLatest(mixed)
        assertEquals(listOf("s1", "s2", "s3"), merged.map { it.id })
        assertTrue(merged.all { it.type == "Series" })
        assertEquals("番剧1", merged[0].name)
        assertEquals("tag1", merged[0].imageTags["Primary"])
        // s2 upgraded with real Series metadata while staying at index 1
        assertEquals("番剧2正式", merged[1].name)
        assertEquals("tag2real", merged[1].imageTags["Primary"])
        assertEquals("番剧3", merged[2].name)
    }

    @Test
    fun episodeNavigationFindsSameSeasonCrossSeasonAndLastEpisode() {
        val episodes = listOf(
            EmbyItem(id = "s2e1", name = "S2E1", type = "Episode", parentIndexNumber = 2, indexNumber = 1),
            EmbyItem(id = "s1e2", name = "S1E2", type = "Episode", parentIndexNumber = 1, indexNumber = 2),
            EmbyItem(id = "s1e1", name = "S1E1", type = "Episode", parentIndexNumber = 1, indexNumber = 1),
        )
        // Same season next
        assertEquals("s1e2", EpisodeNavigation.findNextEpisode(episodes, "s1e1")?.id)
        // Cross season next
        assertEquals("s2e1", EpisodeNavigation.findNextEpisode(episodes, "s1e2")?.id)
        // Last episode -> null
        assertNull(EpisodeNavigation.findNextEpisode(episodes, "s2e1"))
    }

    @Test
    fun detailMemoryCacheEvictsOldestBeyondCapacity() {
        val cache = DetailMemoryCache(maxEntries = 2)
        cache.put(EmbyItem(id = "1", name = "One"))
        cache.put(EmbyItem(id = "2", name = "Two"))
        // Touch "1" so "2" becomes LRU
        assertEquals("One", cache.get("1")?.name)
        cache.put(EmbyItem(id = "3", name = "Three"))
        assertNull(cache.get("2"))
        assertEquals("One", cache.get("1")?.name)
        assertEquals("Three", cache.get("3")?.name)
    }
}

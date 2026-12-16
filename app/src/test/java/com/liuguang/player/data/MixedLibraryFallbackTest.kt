package com.liuguang.player.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class MixedLibraryFallbackTest {

    @Test
    fun fourCollectionTypesResolveExpectedHomeKindAndCategoryParams() {
        // 1. movies
        assertEquals(HomeRowQueryKind.LATEST, HomeRowQueryPolicy.resolveKind("movies"))
        assertEquals(CategoryListMode.MOVIES, CategoryListMode.fromCollectionType("movies"))
        val moviesParams = CategoryQueryBuilder.buildQueryParams("v1", CategoryListMode.MOVIES, 0, 50)
        assertEquals("Movie", moviesParams["IncludeItemTypes"])
        assertEquals("true", moviesParams["Recursive"])

        // 2. tvshows
        assertEquals(HomeRowQueryKind.TVSHOWS, HomeRowQueryPolicy.resolveKind("tvshows"))
        assertEquals(CategoryListMode.TVSHOWS, CategoryListMode.fromCollectionType("tvshows"))
        val tvParams = CategoryQueryBuilder.buildQueryParams("v2", CategoryListMode.TVSHOWS, 0, 50)
        assertEquals("Series", tvParams["IncludeItemTypes"])
        assertEquals("true", tvParams["Recursive"])

        // 3. boxsets
        assertEquals(HomeRowQueryKind.LATEST, HomeRowQueryPolicy.resolveKind("boxsets"))
        assertEquals(CategoryListMode.BOXSETS, CategoryListMode.fromCollectionType("boxsets"))
        val boxParams = CategoryQueryBuilder.buildQueryParams("v3", CategoryListMode.BOXSETS, 0, 50)
        assertFalse(boxParams.containsKey("Recursive"))
        assertFalse(boxParams.containsKey("IncludeItemTypes"))

        // 4. empty / mixed / folders / homevideos / unknown
        listOf(null, "", "mixed", "folders", "homevideos", "other").forEach { ct ->
            assertEquals("Failed for collectionType=$ct", HomeRowQueryKind.MIXED_RECURSIVE, HomeRowQueryPolicy.resolveKind(ct))
            assertEquals("Failed for collectionType=$ct", CategoryListMode.MIXED, CategoryListMode.fromCollectionType(ct))
        }
        val mixedParams = CategoryQueryBuilder.buildQueryParams("v4", CategoryListMode.MIXED, 0, 50)
        assertEquals("true", mixedParams["Recursive"])
        assertEquals("Movie,Series", mixedParams["IncludeItemTypes"])
        assertEquals("DateCreated", mixedParams["SortBy"])
        assertEquals("Descending", mixedParams["SortOrder"])

        val mixedHomeParams = HomeRowQueryPolicy.buildMixedHomeQueryParams("v4", limit = 16)
        assertEquals("true", mixedHomeParams["Recursive"])
        assertEquals("Movie,Series", mixedHomeParams["IncludeItemTypes"])
        assertEquals("16", mixedHomeParams["Limit"])
        assertEquals("PrimaryImageAspectRatio", mixedHomeParams["Fields"])
    }

    @Test
    fun majorityGenericFoldersTriggersFallbackAndRemembersLibrary() = runBlocking {
        val latestCalls = AtomicInteger(0)
        val mixedCalls = AtomicInteger(0)
        val fallbackFlags = mutableListOf<Boolean>()

        val fakeSource = object : HomeDataSource {
            override suspend fun getResumeItems(userId: String, limit: Int): List<EmbyItem> = emptyList()
            override suspend fun getViews(userId: String): List<EmbyItem> = emptyList()

            override suspend fun getLatestItems(userId: String, parentId: String, limit: Int): List<EmbyItem> {
                latestCalls.incrementAndGet()
                return listOf(
                    EmbyItem(id = "f1", name = "日剧", type = "Folder", isFolder = true),
                    EmbyItem(id = "f2", name = "韩剧", type = "Folder", isFolder = true),
                    EmbyItem(id = "f3", name = "欧美剧", type = "CollectionFolder", isFolder = true),
                    EmbyItem(id = "m1", name = "电影1", type = "Movie", isFolder = false),
                )
            }

            override suspend fun getMixedHomeItems(
                userId: String,
                parentId: String,
                limit: Int,
                isFallback: Boolean,
            ): List<EmbyItem> {
                mixedCalls.incrementAndGet()
                fallbackFlags.add(isFallback)
                return listOf(
                    EmbyItem(id = "s1", name = "剧集A", type = "Series", isFolder = true),
                    EmbyItem(id = "m2", name = "电影B", type = "Movie", isFolder = false),
                )
            }
        }

        val loader = HomeLoader(fakeSource, serverIdProvider = { "srv-1" })
        val moviesView = EmbyItem(id = "lib-1", name = "影剧", collectionType = "movies")

        // 首次：Latest 返回 3 文件夹 + 1 电影 -> 触发兜底重查
        val firstResult = loader.loadCategoryRow("u1", moviesView, limit = 16)
        assertEquals(1, latestCalls.get())
        assertEquals(1, mixedCalls.get())
        assertEquals(listOf(true), fallbackFlags)
        assertEquals(listOf("s1", "m2"), firstResult.map { it.id })

        // 第二次：同一库直接走递归，不再先请求 Latest
        val secondResult = loader.loadCategoryRow("u1", moviesView, limit = 16)
        assertEquals(1, latestCalls.get())
        assertEquals(2, mixedCalls.get())
        assertEquals(listOf(true, false), fallbackFlags)
        assertEquals(listOf("s1", "m2"), secondResult.map { it.id })
    }

    @Test
    fun allMoviesOrSeriesDoNotTriggerFallback() = runBlocking {
        val latestCalls = AtomicInteger(0)
        val mixedCalls = AtomicInteger(0)

        val fakeSource = object : HomeDataSource {
            override suspend fun getResumeItems(userId: String, limit: Int): List<EmbyItem> = emptyList()
            override suspend fun getViews(userId: String): List<EmbyItem> = emptyList()

            override suspend fun getLatestItems(userId: String, parentId: String, limit: Int): List<EmbyItem> {
                latestCalls.incrementAndGet()
                return listOf(
                    EmbyItem(id = "m1", name = "电影1", type = "Movie", isFolder = false),
                    EmbyItem(id = "m2", name = "电影2", type = "Movie", isFolder = false),
                    EmbyItem(id = "b1", name = "合集1", type = "BoxSet", isFolder = true),
                )
            }

            override suspend fun getMixedHomeItems(
                userId: String,
                parentId: String,
                limit: Int,
                isFallback: Boolean,
            ): List<EmbyItem> {
                mixedCalls.incrementAndGet()
                return emptyList()
            }
        }

        val loader = HomeLoader(fakeSource, serverIdProvider = { "srv-1" })
        val moviesView = EmbyItem(id = "lib-movies", name = "电影", collectionType = "movies")

        val result = loader.loadCategoryRow("u1", moviesView, limit = 16)
        assertEquals(1, latestCalls.get())
        assertEquals(0, mixedCalls.get())
        assertEquals(3, result.size)
        assertTrue(result.any { it.id == "b1" })
    }
}

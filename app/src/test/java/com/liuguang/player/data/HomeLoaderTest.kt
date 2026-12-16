package com.liuguang.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class HomeLoaderTest {
    @Test
    fun capsConcurrencyAtSixAndIsolatesCategoryFailures() = runBlocking(Dispatchers.Default) {
        val totalViews = 20
        val failingIds = setOf("v_3", "v_11")
        val inFlight = AtomicInteger(0)
        val peakInFlight = AtomicInteger(0)
        val viewsCallbackInvoked = AtomicBoolean(false)
        val categoryStartedBeforeViews = AtomicBoolean(false)

        val fakeSource = object : HomeDataSource {
            override suspend fun getResumeItems(userId: String, limit: Int): List<EmbyItem> {
                delay(15)
                return listOf(EmbyItem(id = "r_1", name = "Resume 1"))
            }

            override suspend fun getViews(userId: String): List<EmbyItem> {
                delay(10)
                return (1..totalViews).map { EmbyItem(id = "v_$it", name = "Cat $it") }
            }

            override suspend fun getLatestItems(
                userId: String,
                parentId: String,
                limit: Int,
            ): List<EmbyItem> {
                if (!viewsCallbackInvoked.get()) {
                    categoryStartedBeforeViews.set(true)
                }
                val current = inFlight.incrementAndGet()
                peakInFlight.accumulateAndGet(current, ::maxOf)
                try {
                    delay(40)
                    if (parentId in failingIds) {
                        throw IOException("simulated failure for $parentId")
                    }
                    return listOf(EmbyItem(id = "item_$parentId", name = "Item $parentId"))
                } finally {
                    inFlight.decrementAndGet()
                }
            }
        }

        val loadedCategories = Collections.synchronizedSet(HashSet<String>())
        val failedCategories = Collections.synchronizedSet(HashSet<String>())
        val resumeCount = AtomicInteger(0)

        val loader = HomeLoader(fakeSource, maxConcurrency = 6)
        loader.loadProgressive(
            userId = "u_1",
            onResumeLoaded = { resumeCount.set(it.size) },
            onViewsLoaded = { viewsCallbackInvoked.set(true) },
            onCategoryLoaded = { viewId, _ -> loadedCategories.add(viewId) },
            onCategoryFailed = { viewId, _ -> failedCategories.add(viewId) },
        )

        assertTrue("onViewsLoaded should be called", viewsCallbackInvoked.get())
        assertTrue("categories must start after onViewsLoaded", !categoryStartedBeforeViews.get())
        assertEquals(1, resumeCount.get())
        assertTrue("peak concurrency (${peakInFlight.get()}) must be <= 6", peakInFlight.get() <= 6)
        assertTrue("peak concurrency (${peakInFlight.get()}) should run concurrently (>= 2)", peakInFlight.get() >= 2)
        assertEquals(failingIds, failedCategories)
        assertEquals(totalViews - failingIds.size, loadedCategories.size)
    }

    @Test
    fun homeRefreshPolicyRespectsThirtyMinuteTtlAndPlaybackReturnRule() {
        val t0 = 1_000_000L
        assertTrue(HomeRefreshPolicy.shouldAutoRefresh(hasInMemoryData = false, lastRefreshSuccessMs = t0, nowMs = t0 + 10_000L))
        assertTrue(HomeRefreshPolicy.shouldAutoRefresh(hasInMemoryData = true, lastRefreshSuccessMs = 0L, nowMs = t0))
        // Within 30 minutes -> do NOT auto refresh
        assertTrue(!HomeRefreshPolicy.shouldAutoRefresh(hasInMemoryData = true, lastRefreshSuccessMs = t0, nowMs = t0 + 29L * 60L * 1000L + 59_999L))
        // At 30 minutes -> auto refresh
        assertTrue(HomeRefreshPolicy.shouldAutoRefresh(hasInMemoryData = true, lastRefreshSuccessMs = t0, nowMs = t0 + 30L * 60L * 1000L))
        // Returning from playback refreshes Resume only; returning from detail does 0 requests
        assertTrue(HomeRefreshPolicy.shouldRefreshResumeOnlyOnCacheHit(returningFromPlayback = true))
        assertTrue(!HomeRefreshPolicy.shouldRefreshResumeOnlyOnCacheHit(returningFromPlayback = false))
    }

    @Test
    fun coldStartLoadsOnlyVisibleCategoriesAndUsesSeriesQueryForTvShows() = runBlocking(Dispatchers.Default) {
        val totalViews = 29
        val latestCalls = AtomicInteger(0)
        val tvShowsSeriesCalls = AtomicInteger(0)

        val fakeSource = object : HomeDataSource {
            override suspend fun getResumeItems(userId: String, limit: Int): List<EmbyItem> =
                listOf(EmbyItem(id = "r_1", name = "Resume 1"))

            override suspend fun getViews(userId: String): List<EmbyItem> =
                (1..totalViews).map { idx ->
                    EmbyItem(
                        id = "v_$idx",
                        name = "Cat $idx",
                        collectionType = if (idx == 2) "tvshows" else "movies",
                    )
                }

            override suspend fun getLatestItems(userId: String, parentId: String, limit: Int): List<EmbyItem> {
                latestCalls.incrementAndGet()
                return listOf(EmbyItem(id = "m_$parentId", name = "Movie $parentId"))
            }

            override suspend fun getTvShowsHomeItems(userId: String, parentId: String, limit: Int): List<EmbyItem> {
                tvShowsSeriesCalls.incrementAndGet()
                return listOf(EmbyItem(id = "s_$parentId", name = "Series $parentId", type = "Series"))
            }
        }

        val loadedIds = Collections.synchronizedSet(HashSet<String>())
        val loader = HomeLoader(fakeSource, maxConcurrency = 4)
        loader.loadInitialVisible(
            userId = "u_1",
            initialVisibleCategoryCount = 3,
            onResumeLoaded = {},
            onViewsLoaded = {},
            onCategoryLoaded = { id, _ -> loadedIds.add(id) },
            onCategoryFailed = { _, _ -> },
        )

        // Only 3 visible categories loaded (2 movies via Latest + 1 tvshows via Series), not all 29
        assertEquals(setOf("v_1", "v_2", "v_3"), loadedIds)
        assertEquals(2, latestCalls.get())
        assertEquals(1, tvShowsSeriesCalls.get())
    }

    @Test
    fun refreshResumeForCacheHitRequestsResumeLimit3Only() = runBlocking(Dispatchers.Default) {
        val resumeCalls = AtomicInteger(0)
        val resumeLimitCaptured = AtomicInteger(0)
        val viewsCalls = AtomicInteger(0)
        val latestCalls = AtomicInteger(0)

        val fakeSource = object : HomeDataSource {
            override suspend fun getResumeItems(userId: String, limit: Int): List<EmbyItem> {
                resumeCalls.incrementAndGet()
                resumeLimitCaptured.set(limit)
                return listOf(EmbyItem(id = "93715", name = "Item 93715"))
            }

            override suspend fun getViews(userId: String): List<EmbyItem> {
                viewsCalls.incrementAndGet()
                return emptyList()
            }

            override suspend fun getLatestItems(userId: String, parentId: String, limit: Int): List<EmbyItem> {
                latestCalls.incrementAndGet()
                return emptyList()
            }
        }

        val loader = HomeLoader(fakeSource, maxConcurrency = 6)
        var delivered = emptyList<EmbyItem>()
        loader.refreshResumeForCacheHit(userId = "u_1", limit = 3) { loaded ->
            delivered = loaded
        }

        assertEquals(1, resumeCalls.get())
        assertEquals(3, resumeLimitCaptured.get())
        assertEquals(0, viewsCalls.get())
        assertEquals(0, latestCalls.get())
        assertEquals(1, delivered.size)
        assertEquals("93715", delivered.first().id)
    }
}

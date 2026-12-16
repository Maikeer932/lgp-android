package com.liuguang.player.data

import com.liuguang.player.ui.detail.DetailInitialDisplayPolicy
import com.liuguang.player.ui.viewmodel.CategoryViewModel
import com.liuguang.player.ui.viewmodel.SeriesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class NavigationAndDiagnosticsTest {
    @Test
    fun categoryViewModelPreservesDataAndPaginationAcrossReturnsWithZeroRefetch() = runBlocking(Dispatchers.Default) {
        val vm = CategoryViewModel()
        val fetchCount = AtomicInteger(0)

        val page0Items = (1..50).map { EmbyItem(id = "m_$it", name = "Movie $it", type = "Movie") }
        val page1Items = (51..60).map { EmbyItem(id = "m_$it", name = "Movie $it", type = "Movie") }

        vm.ensureLoaded(
            serverId = "srv1",
            viewId = "v1",
            listMode = CategoryListMode.MOVIES,
            scope = this,
        ) { start, _ ->
            fetchCount.incrementAndGet()
            if (start == 0) ItemsResponse(items = page0Items, totalRecordCount = 60)
            else ItemsResponse(items = page1Items, totalRecordCount = 0)
        }
        // Let coroutine finish
        kotlinx.coroutines.yield()
        kotlinx.coroutines.delay(20)

        assertEquals(1, fetchCount.get())
        assertEquals(50, vm.uiState.value.items.size)
        assertFalse(vm.uiState.value.initialLoading)
        assertFalse(vm.uiState.value.reachedEnd)

        // Load page 2
        vm.loadMore(scope = this) { start, _ ->
            fetchCount.incrementAndGet()
            assertEquals(50, start)
            ItemsResponse(items = page1Items, totalRecordCount = 0)
        }
        kotlinx.coroutines.delay(20)

        assertEquals(2, fetchCount.get())
        assertEquals(60, vm.uiState.value.items.size)
        assertTrue(vm.uiState.value.reachedEnd)

        // Simulate returning from DetailScreen: ensureLoaded called again -> MUST NOT re-fetch!
        vm.ensureLoaded(
            serverId = "srv1",
            viewId = "v1",
            listMode = CategoryListMode.MOVIES,
            scope = this,
        ) { _, _ ->
            fetchCount.incrementAndGet()
            ItemsResponse()
        }
        kotlinx.coroutines.delay(20)

        assertEquals(2, fetchCount.get())
        assertEquals(60, vm.uiState.value.items.size)
        assertFalse(vm.uiState.value.initialLoading)
    }

    @Test
    fun seriesViewModelPreservesEpisodesAcrossReturnsWithZeroRefetch() = runBlocking(Dispatchers.Default) {
        val vm = SeriesViewModel()
        val detailCache = DetailMemoryCache()
        val epsCache = SeriesEpisodesMemoryCache()
        val calls = AtomicInteger(0)

        vm.ensureLoaded(
            serverId = "srv1",
            seriesId = "s1",
            detailMemoryCache = detailCache,
            seriesEpisodesMemoryCache = epsCache,
            scope = this,
            fetchDetail = {
                calls.incrementAndGet()
                EmbyItem(id = "s1", name = "番剧A", type = "Series")
            },
            fetchEpisodes = {
                calls.incrementAndGet()
                listOf(EmbyItem(id = "e1", name = "第1集", type = "Episode", indexNumber = 1))
            },
        )
        kotlinx.coroutines.delay(20)
        assertEquals(2, calls.get())
        assertEquals(1, vm.uiState.value.episodes.size)

        // Returning from episode DetailScreen -> 0 requests
        vm.ensureLoaded(
            serverId = "srv1",
            seriesId = "s1",
            detailMemoryCache = detailCache,
            seriesEpisodesMemoryCache = epsCache,
            scope = this,
            fetchDetail = {
                calls.incrementAndGet()
                EmbyItem(id = "s1", name = "番剧A", type = "Series")
            },
            fetchEpisodes = {
                calls.incrementAndGet()
                emptyList()
            },
        )
        kotlinx.coroutines.delay(20)
        assertEquals(2, calls.get())
        assertEquals(1, vm.uiState.value.episodes.size)
    }

    @Test
    fun previewCacheAvoidsFullPageSpinnerAndAllowsImmediatePlay() {
        val previewCache = ItemPreviewCache(maxEntries = 50)
        val preview = EmbyItem(
            id = "m_100",
            name = "测试影片",
            type = "Movie",
            productionYear = 2025,
            imageTags = mapOf("Primary" to "tag1"),
        )
        previewCache.put(preview, serverId = "srv1")

        // Hit on same server -> no full-page spinner, playable immediately
        val hit = previewCache.get("m_100", serverId = "srv1")
        assertNotNull(hit)
        assertFalse(DetailInitialDisplayPolicy.shouldShowFullPageSpinner(detailCached = null, previewCached = hit))
        assertTrue(DetailInitialDisplayPolicy.canPlayImmediately(hit!!))

        // Miss on other server -> full-page spinner
        val miss = previewCache.get("m_100", serverId = "srv2")
        assertTrue(DetailInitialDisplayPolicy.shouldShowFullPageSpinner(detailCached = null, previewCached = miss))
    }

    @Test
    fun posterImageResolverHandlesPrimaryThumbAndPlaceholder() {
        val base = "https://emby.example.com/emby"

        // 1. Primary present -> Primary URL with tag
        val withPrimary = EmbyItem(
            id = "1",
            name = "Has Primary",
            type = "Movie",
            imageTags = mapOf("Primary" to "p123", "Thumb" to "t456"),
        )
        val r1 = PosterImageResolver.resolveCardImage(base, withPrimary)
        assertTrue(r1 is CardImageResult.Url)
        assertEquals("Primary", (r1 as CardImageResult.Url).imageType)
        assertTrue(r1.url.contains("/Items/1/Images/Primary") && r1.url.contains("tag=p123"))

        // 2. No Primary, Thumb present -> Thumb URL with tag
        val withThumbOnly = EmbyItem(
            id = "2",
            name = "Has Thumb Only",
            type = "Series",
            imageTags = mapOf("Thumb" to "t789"),
        )
        val r2 = PosterImageResolver.resolveCardImage(base, withThumbOnly)
        assertTrue(r2 is CardImageResult.Url)
        assertEquals("Thumb", (r2 as CardImageResult.Url).imageType)
        assertTrue(r2.url.contains("/Items/2/Images/Thumb") && r2.url.contains("tag=t789"))

        // 3. Neither Primary nor Thumb -> Placeholder (0 image requests)
        val folderNoImg = EmbyItem(
            id = "3",
            name = "欧美剧",
            type = "Folder",
            isFolder = true,
            imageTags = emptyMap(),
        )
        val r3 = PosterImageResolver.resolveCardImage(base, folderNoImg)
        assertTrue(r3 is CardImageResult.Placeholder)
        assertTrue((r3 as CardImageResult.Placeholder).isFolder)
    }

    @Test
    fun diagnosticPathNormalizationAndPerServerBreakdownWork() {
        assertEquals(
            "/Users/{id}/Items/{id}",
            RequestCounter.normalizePathTemplate("https://emby.example.com/Users/abc123/Items/def456?Fields=Overview"),
        )
        assertEquals(
            "/emby/Users/{id}/Items/{id}",
            RequestCounter.normalizePathTemplate("https://emby.example.com/emby/Users/u_99/Items/887766"),
        )
        assertEquals(
            "/System/Info/Public",
            RequestCounter.normalizePathTemplate("https://jf.dqx99999.shop/System/Info/Public"),
        )
        assertEquals(
            "/Videos/ActiveEncodings",
            RequestCounter.normalizePathTemplate("https://emby.example.com/Videos/ActiveEncodings?DeviceId=d1&PlaySessionId=p1"),
        )

        val counter = RequestCounter()
        counter.recordUrl("https://jf.dqx99999.shop/System/Info/Public", "GET", serverId = "gallery")
        counter.recordUrl("https://jf.dqx99999.shop/System/Info/Public", "GET", serverId = "gallery")
        counter.recordUrl("https://jf.dqx99999.shop/Items/111/PlaybackInfo", "POST", serverId = "gallery")
        counter.recordPlaybackInfoReason(PlaybackInfoReason.PREFETCH, serverId = "gallery")

        counter.recordUrl("https://other.example.com/Items/222/PlaybackInfo", "POST", serverId = "other")
        counter.recordPlaybackInfoReason(PlaybackInfoReason.START_PLAYBACK, serverId = "other")

        val gSnap = counter.snapshot("gallery")
        assertEquals(3, gSnap.totalApiCount)
        assertEquals(1, gSnap.playbackInfoByReason[PlaybackInfoReason.PREFETCH])
        assertEquals(0, gSnap.playbackInfoByReason[PlaybackInfoReason.START_PLAYBACK])
        assertEquals(listOf("/System/Info/Public" to 2), gSnap.otherTopPaths)

        val oSnap = counter.snapshot("other")
        assertEquals(1, oSnap.totalApiCount)
        assertEquals(1, oSnap.playbackInfoByReason[PlaybackInfoReason.START_PLAYBACK])
        assertEquals(0, oSnap.playbackInfoByReason[PlaybackInfoReason.PREFETCH])
    }
}

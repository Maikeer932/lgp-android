package com.liuguang.player.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

interface HomeDataSource {
    suspend fun getResumeItems(userId: String, limit: Int = 20): List<EmbyItem>
    suspend fun getViews(userId: String): List<EmbyItem>
    suspend fun getLatestItems(userId: String, parentId: String, limit: Int = 16): List<EmbyItem>
    suspend fun getTvShowsHomeItems(userId: String, parentId: String, limit: Int = 16): List<EmbyItem> =
        getLatestItems(userId, parentId, limit)
    suspend fun getMixedHomeItems(
        userId: String,
        parentId: String,
        limit: Int = 16,
        isFallback: Boolean = false,
    ): List<EmbyItem> = getLatestItems(userId, parentId, limit)
    suspend fun getBoxSetsHomeItems(userId: String, parentId: String, limit: Int = 16): List<EmbyItem> =
        getLatestItems(userId, parentId, limit)
}

class HomeLoader(
    private val dataSource: HomeDataSource,
    private val maxConcurrency: Int = 6,
    private val serverIdProvider: () -> String = { "" },
) {
    // 记住触发过普通文件夹兜底的库（按 serverId:viewId 隔离），后续直接走递归查询不再先发 Latest
    private val rememberedRecursiveViews = ConcurrentHashMap.newKeySet<String>()
    /**
     * Loads Resume and Views in parallel only (2 requests). Individual category rows are
     * loaded lazily via [loadCategoryRow] as they become visible on screen.
     */
    suspend fun loadInitialHeader(
        userId: String,
        onResumeLoaded: (List<EmbyItem>) -> Unit,
        onViewsLoaded: (List<EmbyItem>) -> Unit,
    ): List<EmbyItem> = coroutineScope {
        val resumeDeferred = async {
            runCatching { dataSource.getResumeItems(userId) }
        }
        val viewsDeferred = async {
            dataSource.getViews(userId)
        }
        val resumeJob = launch {
            resumeDeferred.await().onSuccess { onResumeLoaded(it) }
        }
        val views = viewsDeferred.await()
        onViewsLoaded(views)
        resumeJob.join()
        views
    }

    /**
     * Loads a single category row for the Home screen:
     * - movies / boxsets: Items/Latest
     * - tvshows: Recursive=true&IncludeItemTypes=Series
     * - mixed / folders / homevideos / unknown: Recursive=true&IncludeItemTypes=Movie,Series
     * - Fallback: if > 50% of returned items are generic folders, re-query once recursively and
     *   remember this library for the current server so future refreshes go directly to recursive.
     */
    suspend fun loadCategoryRow(
        userId: String,
        view: EmbyItem,
        limit: Int = 16,
    ): List<EmbyItem> {
        val memoryKey = "${serverIdProvider()}:${view.id}"
        if (memoryKey in rememberedRecursiveViews) {
            return dataSource.getMixedHomeItems(userId, view.id, limit = limit, isFallback = false)
        }

        val kind = HomeRowQueryPolicy.resolveKind(view.collectionType)
        val initial = if (view.collectionType.equals("boxsets", ignoreCase = true)) {
            // 0.4.7 女优馆/合集在首页横排同样保持服务端按作品数量倒序排列，与点进女优馆内部一致
            dataSource.getBoxSetsHomeItems(userId, view.id, limit = limit)
        } else {
            when (kind) {
                HomeRowQueryKind.TVSHOWS -> dataSource.getTvShowsHomeItems(userId, view.id, limit = limit)
                HomeRowQueryKind.MIXED_RECURSIVE -> dataSource.getMixedHomeItems(userId, view.id, limit = limit, isFallback = false)
                HomeRowQueryKind.LATEST -> dataSource.getLatestItems(userId, view.id, limit = limit)
            }
        }

        if (kind != HomeRowQueryKind.MIXED_RECURSIVE && HomeRowQueryPolicy.isMajorityGenericFolders(initial)) {
            rememberedRecursiveViews.add(memoryKey)
            return dataSource.getMixedHomeItems(userId, view.id, limit = limit, isFallback = true)
        }
        return initial
    }

    /**
     * Loads Resume + Views + only the specified initial visible category count (default 3)
     * to keep cold-start API requests <= 8. Remaining categories are loaded lazily on scroll.
     */
    suspend fun loadInitialVisible(
        userId: String,
        initialVisibleCategoryCount: Int = 3,
        onResumeLoaded: (List<EmbyItem>) -> Unit,
        onViewsLoaded: (List<EmbyItem>) -> Unit,
        onCategoryLoaded: (viewId: String, items: List<EmbyItem>) -> Unit,
        onCategoryFailed: (viewId: String, error: Throwable) -> Unit,
    ) = coroutineScope {
        val views = loadInitialHeader(
            userId = userId,
            onResumeLoaded = onResumeLoaded,
            onViewsLoaded = onViewsLoaded,
        )
        val initialViews = views.take(initialVisibleCategoryCount.coerceAtLeast(0))
        val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
        initialViews.map { view ->
            async {
                semaphore.withPermit {
                    try {
                        val items = loadCategoryRow(userId, view, limit = 16)
                        onCategoryLoaded(view.id, items)
                    } catch (e: Throwable) {
                        onCategoryFailed(view.id, e)
                    }
                }
            }
        }.awaitAll()
    }

    /**
     * Loads Resume, Views, and all categories progressively (used for pull-to-refresh or legacy callers).
     */
    suspend fun loadProgressive(
        userId: String,
        onResumeLoaded: (List<EmbyItem>) -> Unit,
        onViewsLoaded: (List<EmbyItem>) -> Unit,
        onCategoryLoaded: (viewId: String, items: List<EmbyItem>) -> Unit,
        onCategoryFailed: (viewId: String, error: Throwable) -> Unit,
    ) = coroutineScope {
        val views = loadInitialHeader(
            userId = userId,
            onResumeLoaded = onResumeLoaded,
            onViewsLoaded = onViewsLoaded,
        )

        val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
        val categoryJobs = views.map { view ->
            async {
                semaphore.withPermit {
                    try {
                        val items = loadCategoryRow(userId, view, limit = 16)
                        onCategoryLoaded(view.id, items)
                    } catch (e: Throwable) {
                        onCategoryFailed(view.id, e)
                    }
                }
            }
        }
        categoryJobs.awaitAll()
    }

    /**
     * Lightweight resume refresh used when returning from playback while Home cache is fresh.
     */
    suspend fun refreshResumeForCacheHit(
        userId: String,
        limit: Int = 20,
        onResumeLoaded: suspend (List<EmbyItem>) -> Unit,
    ) {
        runCatching { dataSource.getResumeItems(userId, limit = limit) }
            .onSuccess { onResumeLoaded(it) }
    }
}
